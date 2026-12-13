package iad1tya.echo.music.ui.newui

import iad1tya.echo.music.ui.screens.settings.SettingsSearchSubmenu

/*
 * WHERE A SETTINGS-SEARCH RESULT LIVES (registry row 1160).
 *
 * Owner 2026-12-13: «Que todos los ajustes, submenú, todo lo que esté en Ajustes, todo esté indexado». Each result of the
 * Ajustes search says under its title where it is — «Ajustes ▸ Apariencia ▸ Tipo de aparato» — built from the Ajustes index
 * rows (what the user taps there), the two-pane map of sub-pages (AuraSettingsPanes.kt) and the search index itself.
 *
 * Pure (no Android, no Compose): tested on the JVM.
 */

const val AURA_SETTINGS_SEARCH_PATH_ROOT = "Ajustes"
const val AURA_SETTINGS_SEARCH_PATH_SEPARATOR = " ▸ "

/**
 * Pure: the name of each page of the search index — the section most of its entries carry (a tie goes to the first one seen),
 * keyed by the route without its query.
 */
fun auraSettingsSearchPageNames(entries: List<Triple<String, String, String>>): Map<String, String> =
    entries.groupBy { auraSettingsRouteBase(it.third) ?: it.third }
        .mapValues { (_, rows) -> rows.groupingBy { it.second }.eachCount().maxBy { it.value }.key }

/**
 * Pure: the path under a search result. [indexLabels]: route → the title of its row in the Ajustes index; [pageNames]: see
 * [auraSettingsSearchPageNames]. A sub-page goes under the page it opens from ([AURA_SETTINGS_PANE_CHILDREN],
 * [AURA_SETTINGS_PANE_FROM_SETTINGS]). [section] is added when it names a block of the page rather than the page itself,
 * [opener] (the row that opens the picker the result is a choice of) last. A crumb already on the path is not repeated.
 */
fun auraSettingsSearchPath(
    route: String,
    section: String?,
    opener: String?,
    indexLabels: Map<String, String>,
    pageNames: Map<String, String>,
): String {
    val base = auraSettingsRouteBase(route) ?: route
    val parent = (AURA_SETTINGS_PANE_CHILDREN[base] ?: AURA_SETTINGS_PANE_FROM_SETTINGS[base])?.takeIf { it != base }
    val crumbs = mutableListOf(AURA_SETTINGS_SEARCH_PATH_ROOT)
    fun add(label: String?) {
        if (!label.isNullOrBlank() && crumbs.none { it.equals(label, ignoreCase = true) }) crumbs += label
    }
    if (parent != null) add(indexLabels[parent] ?: pageNames[parent])
    add(indexLabels[base] ?: pageNames[base])
    if (section != pageNames[base]) add(section)
    add(opener)
    return crumbs.joinToString(AURA_SETTINGS_SEARCH_PATH_SEPARATOR)
}

/** Pure: each submenu item, keyed by (item, route without its query), → the rows that open a submenu holding it, in order. */
fun auraSettingsSearchOpeners(submenus: List<SettingsSearchSubmenu>): Map<Pair<String, String>, List<String>> =
    submenus
        .flatMap { submenu -> submenu.items.map { item -> (item to (auraSettingsRouteBase(submenu.route) ?: submenu.route)) to submenu.opener } }
        .groupBy({ it.first }, { it.second })

/**
 * Pure: the row that opens the submenu the index entry ([title], [section], [route]) belongs to, or null when it is a row of
 * the page itself. The same words can be a choice of two pickers of one page («Predeterminado»): the entry's own section names
 * its picker then; otherwise the first submenu holding it.
 */
fun auraSettingsSearchOpener(
    openers: Map<Pair<String, String>, List<String>>,
    title: String,
    section: String,
    route: String,
): String? {
    val candidates = openers[title to (auraSettingsRouteBase(route) ?: route)] ?: return null
    return candidates.firstOrNull { it == section } ?: candidates.first()
}
