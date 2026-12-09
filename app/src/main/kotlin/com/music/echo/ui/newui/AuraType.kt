package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.ui.theme.AppFontFamily
import iad1tya.echo.music.ui.theme.AppTypography
import iad1tya.echo.music.ui.theme.AuraInterDisplay
import iad1tya.echo.music.ui.theme.AuraInterText

/**
 * Row 1024 (owner 2026-12-09: «la misma tipografía» as BitChord, «no en el reproductor estilo Tidal», «la búsqueda de Aura
 * déjamela como está»): true while the new design (Ajustes ▸ Apariencia) is on outside TV / car — the app's text is then
 * Inter on BitChord's scale ([AuraInterType], [iad1tya.echo.music.ui.theme.AuraInterTypography]). Provided once, by
 * [iad1tya.echo.music.ui.theme.echomusicTheme]; false everywhere else, which is today's type, unchanged.
 */
val LocalAuraInterFace = staticCompositionLocalOf { false }

/** True inside [AuraKeepTodayFace]: the full-screen player and Buscar keep today's face. */
internal val LocalAuraKeepTodayFace = staticCompositionLocalOf { false }

/**
 * The full-screen player (its menu and its queue) and the Buscar screens keep today's type while the rest of the app wears
 * Inter: [AuraType] answers with [AuraTodayType] in here, and Material's scale is [AppTypography] again. [keep] false lets
 * the app's face through without changing the tree (the menus' outlet follows the player's sheet). With the new type not
 * in force this is the content itself, nothing around it.
 */
@Composable
fun AuraKeepTodayFace(keep: Boolean = true, content: @Composable () -> Unit) {
    if (!LocalAuraInterFace.current) {
        content()
        return
    }
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme,
        shapes = MaterialTheme.shapes,
        typography = if (keep) AppTypography else MaterialTheme.typography,
    ) {
        CompositionLocalProvider(LocalAuraKeepTodayFace provides (keep || LocalAuraKeepTodayFace.current), content = content)
    }
}

/** True where [AuraType] answers with Inter: the new design on a phone, outside [AuraKeepTodayFace]. */
@Composable
@ReadOnlyComposable
internal fun auraInterInForce(): Boolean = LocalAuraInterFace.current && !LocalAuraKeepTodayFace.current

/**
 * Row 1056: the label of a menu row — the ⋯ menus ([iad1tya.echo.music.ui.component.Material3MenuGroup]) and the glass slab
 * rows that look like them (row 498). With Inter, BitChord's menu row (IosMenu.kt `IosMenuRow`: 17 sp on 21 at −0.3);
 * otherwise [AuraType.MenuLabel]. Ajustes keeps [AuraType.MenuLabel].
 */
@Composable
@ReadOnlyComposable
internal fun auraMenuRowLabel(): TextStyle =
    if (auraInterInForce()) AuraType.MenuLabel.copy(fontSize = 17.sp, lineHeight = 21.sp, letterSpacing = (-0.3).sp) else AuraType.MenuLabel

@Composable
@ReadOnlyComposable
private fun face(inter: TextStyle, today: TextStyle): TextStyle = if (auraInterInForce()) inter else today

/**
 * Row 1024: Inter's screen title is BitChord's 34 sp, wider than today's 29 sp. Where it would not fit on one line (large
 * font on a ~360 dp phone: «Biblioteca») it shrinks step by step, down to 85 % of today's size, instead of ellipsizing a
 * title that fitted in today's face. Where it fits, it is the full 34 sp. Only with [auraInterInForce].
 */
internal val AuraScreenTitleAutoSize: TextAutoSize
    get() = TextAutoSize.StepBased(
        minFontSize = AuraTodayType.ScreenTitle.fontSize * 0.85f,
        maxFontSize = AuraInterType.ScreenTitle.fontSize,
    )

/**
 * The app's text styles. Each one is today's ([AuraTodayType]) or, with [LocalAuraInterFace], Inter's ([AuraInterType]);
 * the monospace ones (technical data and tracked section labels) and the TIDAL player's own two are the same in both.
 */
object AuraType {
    val ScreenTitle: TextStyle
        @Composable @ReadOnlyComposable get() = face(AuraInterType.ScreenTitle, AuraTodayType.ScreenTitle)
    val SheetTitle: TextStyle
        @Composable @ReadOnlyComposable get() = face(AuraInterType.SheetTitle, AuraTodayType.SheetTitle)
    val PlayerTitle: TextStyle
        @Composable @ReadOnlyComposable get() = face(AuraInterType.PlayerTitle, AuraTodayType.PlayerTitle)
    val PlayerArtist: TextStyle
        @Composable @ReadOnlyComposable get() = face(AuraInterType.PlayerArtist, AuraTodayType.PlayerArtist)
    val NewDesignPlayerTitle = AuraTodayType.NewDesignPlayerTitle
    val NewDesignPlayerArtist = AuraTodayType.NewDesignPlayerArtist
    val RowTitle: TextStyle
        @Composable @ReadOnlyComposable get() = face(AuraInterType.RowTitle, AuraTodayType.RowTitle)
    val RowSubtitle: TextStyle
        @Composable @ReadOnlyComposable get() = face(AuraInterType.RowSubtitle, AuraTodayType.RowSubtitle)
    val MenuLabel: TextStyle
        @Composable @ReadOnlyComposable get() = face(AuraInterType.MenuLabel, AuraTodayType.MenuLabel)
    val MiniTitle: TextStyle
        @Composable @ReadOnlyComposable get() = face(AuraInterType.MiniTitle, AuraTodayType.MiniTitle)
    val MiniArtist: TextStyle
        @Composable @ReadOnlyComposable get() = face(AuraInterType.MiniArtist, AuraTodayType.MiniArtist)
    val ContentSection: TextStyle
        @Composable @ReadOnlyComposable get() = face(AuraInterType.ContentSection, AuraTodayType.ContentSection)
    val CoverTitle: TextStyle
        @Composable @ReadOnlyComposable get() = face(AuraInterType.CoverTitle, AuraTodayType.CoverTitle)
    val SectionLabel = AuraTodayType.SectionLabel
    val MenuGroupLabel = AuraTodayType.MenuGroupLabel
    val Technical = AuraTodayType.Technical
    val Timecode = AuraTodayType.Timecode
    val NewDesignTimecode = AuraTodayType.NewDesignTimecode
    val QualityBadge = AuraTodayType.QualityBadge
    val NavLabel: TextStyle
        @Composable @ReadOnlyComposable get() = face(AuraInterType.NavLabel, AuraTodayType.NavLabel)
    val Chip: TextStyle
        @Composable @ReadOnlyComposable get() = face(AuraInterType.Chip, AuraTodayType.Chip)
    val CalloutTitle: TextStyle
        @Composable @ReadOnlyComposable get() = face(AuraInterType.CalloutTitle, AuraTodayType.CalloutTitle)
    val CalloutSubtitle: TextStyle
        @Composable @ReadOnlyComposable get() = face(AuraInterType.CalloutSubtitle, AuraTodayType.CalloutSubtitle)
}

/**
 * The "Interfaz nueva" type scale.
 *
 * The reference render draws phones at 258 px wide, i.e. a 360 dp phone scaled by ~1.4. Every size here
 * is the render's px value × 1.4, rounded to a whole sp. Do not invent intermediate sizes — if a screen
 * needs something that is not here, the render did not have it.
 *
 * Two families only:
 *  · [AppFontFamily] (Google Sans Flex, the app-wide face) for everything readable.
 *  · [FontFamily.Monospace] for TECHNICAL DATA and SECTION LABELS — the tracked, low-opacity uppercase
 *    strings that make the app look like an instrument (FLAC / 24 BIT / 96 kHz, EQ ON, −1.0 dBFS,
 *    "A CONTINUACIÓN · DE TU LISTA").
 */
internal object AuraTodayType {

    /** Screen title: "Inicio", "Biblioteca", "Ajustes". Render `.h` 21px / w680 / ls -.03em. */
    val ScreenTitle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 29.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.9).sp,
    )

    /** Smaller screen title used by the queue sheet ("En cola"). Render 18px. */
    val SheetTitle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 25.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.7).sp,
    )

    /** Now-playing song title in the full player. Render 15.5px / w620. */
    val PlayerTitle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
    )

    /** Now-playing artist in the full player. Render 11px / opacity .55. */
    val PlayerArtist = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 19.sp,
    )

    /**
     * Owner 2026-12-08 (the new player design, «tipografía… lo más idéntica posible»): the reference's now-playing title —
     * bold, left aligned. The previous design keeps [PlayerTitle].
     * Owner 2026-12-09 (registry 1020, «igual hasta esos mínimos detalles»): 22 → 19 sp, the size TIDAL's title measures on his
     * screenshots (capitals 37 px tall with the round letters' overshoot, y 1739–1775 at 2.625 px/dp; Google Sans Flex's cap is
     * 0.716 em → 19 sp).
     */
    val NewDesignPlayerTitle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp,
    )

    /** The new design's artist line under [NewDesignPlayerTitle]: 16 sp (TIDAL's, measured like the title), drawn muted. */
    val NewDesignPlayerArtist = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 20.sp,
    )

    /**
     * The new design's times and centre label under the timeline (registry 1020): TIDAL's — proportional, not mono, digits
     * 22 px tall on his 2.625 px/dp screenshots (≈ 8.4 dp; Google Sans Flex's digit is 0.748 em → 11.5 sp).
     */
    val NewDesignTimecode = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
    )

    /** Title line of any list row. Render `.t` 11.5px / w620. */
    val RowTitle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.15).sp,
    )

    /** Subtitle line of any list row. Render `.a` 10px / opacity .55. */
    val RowSubtitle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 18.sp,
    )

    /** A menu entry label. Render `.mrow span` 11.5px. */
    val MenuLabel = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 20.sp,
    )

    /** Mini-player title. Render 10.5px. */
    val MiniTitle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 18.sp,
    )

    /** Mini-player artist. Render 9px. */
    val MiniArtist = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 16.sp,
    )

    /**
     * Content section title (Apple Music / YTM hybrid): large readable sans, not mono caps.
     * Used by [AuraSectionHeader] for exploration shelves.
     */
    val ContentSection = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.4).sp,
    )

    /** Title under a shelf cover — slightly tighter than [RowTitle] for dense cards. */
    val CoverTitle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.2).sp,
    )

    /**
     * Tracked uppercase section label. Render `.lb` mono 8px / ls .16em / opacity .5 —
     * "SONANDO", "A CONTINUACIÓN · DE TU LISTA", "BUENAS NOCHES", "RECOMENDADO PARA TI · IA".
     * Callers pass the string ALREADY uppercase (Spanish accents survive; do not `.uppercase()` a
     * localized string at runtime).
     */
    val SectionLabel = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.8.sp,
    )

    /** Menu group header. Render `.mh` mono 8px / ls .14em / opacity .42 — "REPRODUCCIÓN", "MÁS". */
    val MenuGroupLabel = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.6.sp,
    )

    /**
     * Technical data. Render mono 8px / ls .1em / opacity .5 — "FLAC", "24 BIT", "96 kHz",
     * "EQ ON", "V.SEGURO ON", "−1.0 dBFS", "◆ HI-RES", "DESLIZA PARA QUITAR".
     */
    val Technical = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.1.sp,
    )

    /** Elapsed / total time under the progress bar. Render mono 8.5px. */
    val Timecode = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 15.sp,
    )

    /** Per-row quality badge ("24/96", "16/44"). Render `.hz` mono 7.5px. */
    val QualityBadge = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 13.sp,
    )

    /** Bottom-navigation label. Render 8.5px. */
    val NavLabel = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 13.sp,
    )

    /** Library filter chip. Render 10px / w620 when selected. */
    val Chip = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
    )

    /** Title of the "Interfaz nueva" callout card. Render 11px / w620. */
    val CalloutTitle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 19.sp,
    )

    /** Subtitle of the "Interfaz nueva" callout card. Render 9.5px / opacity .6. */
    val CalloutSubtitle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 17.sp,
    )
}

/**
 * Row 1024: [AuraTodayType] in Inter, each style on the step of BitChord's scale that does its job (its Theme.kt): the
 * screen title is its displayLarge (34 sp), sheet and shelf titles its headlineMedium, row and card titles its
 * titleMedium, subtitles its bodyMedium, menu labels its bodyLarge, chips and small labels its labelMedium / labelSmall —
 * that step's weight and letter spacing. Every other size and line height is today's, because rows 870 and 877 build the
 * row, tile and card slots from these line heights.
 */
private object AuraInterType {
    val ScreenTitle = AuraTodayType.ScreenTitle.copy(fontFamily = AuraInterDisplay, fontWeight = FontWeight.W800, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp)
    val SheetTitle = AuraTodayType.SheetTitle.copy(fontFamily = AuraInterDisplay, fontWeight = FontWeight.W700, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.25).sp)
    val PlayerTitle = AuraTodayType.PlayerTitle.copy(fontFamily = AuraInterDisplay, fontWeight = FontWeight.W700, letterSpacing = (-0.25).sp)
    val PlayerArtist = AuraTodayType.PlayerArtist.copy(fontFamily = AuraInterText, fontWeight = FontWeight.W400, letterSpacing = 0.2.sp)
    val RowTitle = AuraTodayType.RowTitle.copy(fontFamily = AuraInterText, fontWeight = FontWeight.W600, letterSpacing = 0.05.sp)
    val RowSubtitle = AuraTodayType.RowSubtitle.copy(fontFamily = AuraInterText, fontWeight = FontWeight.W400, letterSpacing = 0.3.sp)
    val MenuLabel = AuraTodayType.MenuLabel.copy(fontFamily = AuraInterText, fontWeight = FontWeight.W400, letterSpacing = 0.2.sp)
    val MiniTitle = AuraTodayType.MiniTitle.copy(fontFamily = AuraInterText, fontWeight = FontWeight.W600, letterSpacing = 0.05.sp)
    val MiniArtist = AuraTodayType.MiniArtist.copy(fontFamily = AuraInterText, fontWeight = FontWeight.W400, letterSpacing = 0.3.sp)
    val ContentSection = AuraTodayType.ContentSection.copy(fontFamily = AuraInterDisplay, fontWeight = FontWeight.W700, letterSpacing = (-0.25).sp)
    /** Row 1056: BitChord's card title (HomeScreen.kt `ShelfCard`, titleMedium), [RowTitle]'s size and line height, as on Inicio. */
    val CoverTitle = AuraTodayType.CoverTitle.copy(fontFamily = AuraInterText, fontWeight = FontWeight.W600, fontSize = 16.sp, lineHeight = 20.sp, letterSpacing = 0.05.sp)
    val NavLabel = AuraTodayType.NavLabel.copy(fontFamily = AuraInterText, fontWeight = FontWeight.W600, letterSpacing = 0.3.sp)
    val Chip = AuraTodayType.Chip.copy(fontFamily = AuraInterText, fontWeight = FontWeight.W600, letterSpacing = 0.25.sp)
    val CalloutTitle = AuraTodayType.CalloutTitle.copy(fontFamily = AuraInterText, fontWeight = FontWeight.W600, letterSpacing = 0.05.sp)
    val CalloutSubtitle = AuraTodayType.CalloutSubtitle.copy(fontFamily = AuraInterText, fontWeight = FontWeight.W400, letterSpacing = 0.3.sp)
}

/** Every text in the new UI is single-line + ellipsis unless a screen explicitly says otherwise. */
val AuraDefaultOverflow = TextOverflow.Ellipsis
