package iad1tya.echo.music.utils

import java.net.URLEncoder

/**
 * The `{query}` part of a "search/{query}" route. Navigation decodes the route once (Uri.decode keeps a '+' as a '+') and the
 * results screens URL-decode the argument again, so the query is URL-encoded twice: a typed '+' («C++», «Florence + The
 * Machine») then reaches the search as a '+', not as a space, and a space still arrives as a space.
 */
fun searchRouteArg(query: String): String = URLEncoder.encode(URLEncoder.encode(query, "UTF-8"), "UTF-8")
