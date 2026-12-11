

package iad1tya.echo.music.ui.screens

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import iad1tya.echo.music.R

@Immutable
sealed class Screens(
    @StringRes val titleId: Int,
    @DrawableRes val iconIdInactive: Int,
    @DrawableRes val iconIdActive: Int,
    val route: String,
) {
    object Home : Screens(
        titleId = R.string.home,
        iconIdInactive = R.drawable.home_outlined,
        iconIdActive = R.drawable.home_filled,
        route = "home"
    )

    object Search : Screens(
        titleId = R.string.search,
        iconIdInactive = R.drawable.search,
        iconIdActive = R.drawable.search,
        route = "search_input"
    )

    object ListenTogether : Screens(
        titleId = R.string.together,
        iconIdInactive = R.drawable.group_outlined,
        iconIdActive = R.drawable.group_filled,
        route = "listen_together"
    )

    object Library : Screens(
        titleId = R.string.filter_library,
        iconIdInactive = R.drawable.library_music_outlined,
        iconIdActive = R.drawable.library_music_filled,
        route = "library"
    )

    /** New UI only — Apple Music "New" tab. Not in [MainScreens] so the classic bar stays unchanged. */
    object Novedades : Screens(
        titleId = R.string.tab_novedades,
        iconIdInactive = R.drawable.new_release,
        iconIdActive = R.drawable.new_release,
        route = "novedades"
    )

    /**
     * New UI only — live internet radio (RadioBrowser). Not in [MainScreens]: the classic bar keeps Radio
     * on the glass mini shortcut only (row 1029 / RELEASE bullet 9).
     */
    object Radio : Screens(
        titleId = R.string.live_radio,
        iconIdInactive = R.drawable.radio,
        iconIdActive = R.drawable.radio,
        route = "live_radio"
    )

    companion object {
        val MainScreens = listOf(Home, Search, ListenTogether, Library)
        /** BitChord order: Home → Explore → Radio → Library → Search. */
        val NewUiMainScreens = listOf(Home, Novedades, Radio, Library, Search)
    }
}
