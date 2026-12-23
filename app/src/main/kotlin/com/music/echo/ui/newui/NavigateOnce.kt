package iad1tya.echo.music.ui.newui

import androidx.navigation.NavController

/**
 * True when the screen on top of the back stack already IS [route] (`album/<id>`, `artist/<id>`, `local_playlist/<id>`…:
 * same destination pattern, same argument value).
 */
internal fun NavController.isAlreadyAt(route: String): Boolean {
    // Row 1039 (review 6): an album page is the same page with or without `asIs` (opened as itself).
    if (route.startsWith("album/") && '?' in route) return isAlreadyAt(route.substringBefore('?'))
    if ('?' in route) {
        val current = currentBackStackEntry ?: return false
        val pattern = current.destination.route ?: return false
        val args = current.arguments ?: return false
        @Suppress("DEPRECATION")
        return sameQueryRoute(pattern, { name -> args.get(name)?.toString() }, route)
    }
    val id = route.substringAfter('/', "")
    if (id.isEmpty()) return false
    val current = currentBackStackEntry ?: return false
    val args = current.arguments ?: return false
    if (current.destination.route?.startsWith(route.substringBefore('/') + "/") != true) return false
    return args.keySet().any { key -> args.getString(key) == id }
}

/**
 * Navigates to [route] unless you are already there. Owner 2026-10-18 («que la exploración sea lo más lógica posible»):
 * the player's doors to an album / artist / playlist pushed a second copy of the page you were on, so Back had to be
 * pressed twice to leave it. Every door out of the player goes through here.
 */
internal fun NavController.navigateOnce(route: String) {
    if (isAlreadyAt(route)) return
    // Owner 2026-12-22 («pincho al artista y hace parpadeos y vuelve a cargar la misma página»): from an album, its artist's
    // page right below (artist → album → its artist) is gone back to, already loaded, instead of a second copy that loads
    // again. Only from an album page: a search, another artist or a list on top is never closed by this.
    val below = previousBackStackEntry
    if (currentBackStackEntry?.destination?.route == ALBUM_ROUTE && below != null &&
        isArtistPage(below.destination.route, below.arguments?.getString("artistId"), route)
    ) {
        popBackStack()
        return
    }
    navigate(route)
}

/** A back-stack entry ([route], its [artistIdArg]) is the page `artist/<id>` that [target] names. Pure. */
internal fun isArtistPage(route: String?, artistIdArg: String?, target: String): Boolean {
    if (route != "artist/{artistId}" || artistIdArg.isNullOrEmpty()) return false
    val id = target.removePrefix("artist/")
    return target.startsWith("artist/") && '/' !in id && '?' !in id && id == artistIdArg
}

/**
 * Row 1039 (review 3): the album page of [currentAlbumId], on top, gives its place to [albumId]'s (its better edition: Lauren Daigle's
 * real album for her 8-clip bundle), so Back leaves to where the user came from. Nothing when another screen is on top (false).
 * Review 5: when the page below already is [albumId]'s, this one is only closed (never that album twice in a row).
 */
internal fun NavController.replaceAlbum(currentAlbumId: String, albumId: String): Boolean {
    val here = currentBackStackEntry ?: return false
    if (!isAlbumPage(here.destination.route, here.arguments?.getString("albumId"), currentAlbumId)) return false
    val below = previousBackStackEntry
    if (below != null && isAlbumPage(below.destination.route, below.arguments?.getString("albumId"), albumId)) return popBackStack()
    // Row 1262: the page that opens says it took this one's place, with the way to open this one as itself.
    iad1tya.echo.music.viewmodels.AlbumEditions.noteSwap(currentAlbumId, albumId)
    navigate("album/$albumId") { popUpTo(here.destination.id) { inclusive = true } }
    return true
}

/** Row 1039 (review 4): a back-stack entry ([route], its [albumIdArg]) is the album page of [albumId]. */
internal fun isAlbumPage(route: String?, albumIdArg: String?, albumId: String): Boolean =
    route == ALBUM_ROUTE && albumIdArg == albumId

/** The album page's route (NavigationBuilder.kt). Row 1039 (review 5): `asIs=true` — opened as itself from «Otras versiones». */
internal const val ALBUM_ROUTE = "album/{albumId}?asIs={asIs}"

/**
 * Row 995: a route with a query (`artist/<id>/items?browseId=…&params=…`, the page of a list of another platform) is the
 * screen on top when its destination [pattern], filled with that screen's own arguments ([arg]), names the same path and the same
 * non-empty query values. Values in [route] may be URL-encoded; the screen's arguments are already decoded.
 */
internal fun sameQueryRoute(pattern: String, arg: (String) -> String?, route: String): Boolean {
    val filled = Regex("""\{([^}]+)\}""").replace(pattern) { arg(it.groupValues[1]).orEmpty() }
    return queryRouteParts(filled, decode = false) == queryRouteParts(route, decode = true)
}

private fun queryRouteParts(route: String, decode: Boolean): Pair<String, Set<String>> {
    val query = route.substringAfter('?', "").split('&').mapNotNull { pair ->
        val key = pair.substringBefore('=')
        val value = pair.substringAfter('=', "").let { if (decode) java.net.URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") else it }
        if (key.isEmpty() || value.isEmpty()) null else "$key=$value"
    }
    return route.substringBefore('?') to query.toSet()
}
