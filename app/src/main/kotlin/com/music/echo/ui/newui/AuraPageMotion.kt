package iad1tya.echo.music.ui.newui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut

/** BitChord's page fade (its MainActivity.kt: `fadeIn(tween(180)) togetherWith fadeOut(tween(180))`). */
const val AURA_PAGE_FADE_MS = 180

/**
 * Row 1024 (owner 2026-12-09, BitChord's style «hasta las animaciones», new design only): switching between two tabs of the bar
 * swaps without animation — the bar carries its own movement — and pushing a page or going back from one fades
 * [AURA_PAGE_FADE_MS] ms. Adapted from kushagrasinghx/bitchord@06b6585 (GPL-3.0), MainActivity.kt `transitionSpec`.
 */
enum class AuraPageMotion {
    TabSwap,
    PageFade;

    fun enter(): EnterTransition = if (this == TabSwap) EnterTransition.None else fadeIn(tween(AURA_PAGE_FADE_MS))

    fun exit(): ExitTransition = if (this == TabSwap) ExitTransition.None else fadeOut(tween(AURA_PAGE_FADE_MS))
}

/**
 * The page motion for a move from [fromRoute] to [toRoute], or null when the new design's motion is not [on] (the previous
 * design, TV / car): then the app keeps its slide. Also null for any move into or out of Buscar ([isAuraSearchRoute]): the
 * owner keeps Buscar as it is («la búsqueda de Aura déjamela como está»), its transitions included. Both routes among
 * [tabRoutes] = a tab swap. Pure, for test.
 */
fun auraPageMotion(on: Boolean, tabRoutes: List<String?>, fromRoute: String?, toRoute: String?): AuraPageMotion? = when {
    !on -> null
    isAuraSearchRoute(fromRoute) || isAuraSearchRoute(toRoute) -> null
    fromRoute in tabRoutes && toRoute in tabRoutes -> AuraPageMotion.TabSwap
    else -> AuraPageMotion.PageFade
}

/** Buscar and its results: `Screens.Search.route` ("search_input") and "search/{query}" (NavigationBuilder.kt). */
fun isAuraSearchRoute(route: String?): Boolean = route == "search_input" || route?.startsWith("search/") == true
