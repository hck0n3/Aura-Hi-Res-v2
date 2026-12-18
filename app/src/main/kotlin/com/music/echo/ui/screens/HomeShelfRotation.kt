package iad1tya.echo.music.ui.screens

import kotlin.random.Random

/**
 * Row 1678 (owner 2026-12-18, «las secciones rotan: Inicio se siente nuevo cada vez»): the order of Inicio's FREE shelves changes once a
 * day, the same all day long (seeded by the date, never by a recomposition or a refresh).
 *
 * Only [FREE] shelves move, and only among the places free shelves already had: «Seguir escuchando» (the lead shelf), «Estado de ánimo y
 * géneros», «Novedades de tus artistas», the community's lists and the feed's own shelves keep their places, as the owner set them
 * (rows 928, 1031, 1055). The seasonal shelf stays right after «Tus mixes» when it was there. Each free shelf's place comes from its own
 * id and the day, so a shelf that arrives later never reshuffles the others. «Orden aleatorio» keeps its own order (the caller does
 * not call this then). Pure.
 */
internal object HomeShelfRotation {
    val FREE: Set<String> = setOf(
        HomeSection.Mixes.id,
        HomeSection.Discover.id,
        HomeSection.ForgottenFavorites.id,
        HomeSection.MonthTop.id,
        HomeSection.Podcasts.id,
        HomeSection.AccountPlaylists.id,
        HomeSection.DayMix.id, // Row 1679
        HomeSection.OneYearAgo.id, // Row 1680
        HomeSection.LastYearFavorites.id,
    )

    fun isFree(section: HomeSection): Boolean = section.id in FREE

    /** The rank of a free shelf on [epochDay]: from its id and the day only. */
    fun rank(section: HomeSection, epochDay: Long): Long = Random(section.id.hashCode().toLong() * 1_000_003L + epochDay).nextLong()

    fun rotate(sections: List<HomeSection>, epochDay: Long): List<HomeSection> {
        val mixesAt = sections.indexOf(HomeSection.Mixes)
        val seasonalGlued = mixesAt >= 0 && sections.getOrNull(mixesAt + 1) == HomeSection.Seasonal
        val base = if (seasonalGlued) sections.filter { it != HomeSection.Seasonal } else sections
        val slots = base.indices.filter { isFree(base[it]) }
        if (slots.size < 2 && !seasonalGlued) return sections
        val order = slots.map { base[it] }.sortedBy { rank(it, epochDay) }
        val out = base.toMutableList()
        slots.forEachIndexed { i, at -> out[at] = order[i] }
        if (seasonalGlued) out.add(out.indexOf(HomeSection.Mixes) + 1, HomeSection.Seasonal)
        return out
    }
}
