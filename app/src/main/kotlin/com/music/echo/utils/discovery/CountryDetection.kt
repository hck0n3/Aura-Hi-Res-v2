package iad1tya.echo.music.utils.discovery

import java.util.Locale

/**
 * Which country the discovery shelves are for (owner 2026-12-03: «que detecte la ubicación de donde se está escuchando»), with no
 * location permission. The first usable answer wins: the country picked in Ajustes ▸ Contenido, the mobile network the device is on
 * (follows roaming), the SIM's country, the country of the internet connection, the system locale's region, and «us». Sources are
 * asked in that order and only until one answers, so the internet one is not asked when a phone already knows its network. Pure.
 */
object CountryDetection {

    /** Raw answers, any case; null, blank or not two letters = «no answer» («system», «SYSTEM_DEFAULT» included). */
    interface Sources {
        fun explicit(): String?
        fun network(): String?
        fun sim(): String?
        fun internet(): String?
        fun locale(): String?
    }

    const val FALLBACK = "us"

    /** A two-letter ISO country code, lowercase; null for anything else. */
    fun normalize(raw: String?): String? =
        raw?.trim()?.lowercase(Locale.ROOT)?.takeIf { code -> code.length == 2 && code.all { it in 'a'..'z' } }

    fun resolve(sources: Sources): String =
        normalize(sources.explicit())
            ?: normalize(sources.network())
            ?: normalize(sources.sim())
            ?: normalize(sources.internet())
            ?: normalize(sources.locale())
            ?: FALLBACK

    private val STOREFRONT = Regex("""^(?:https?://music\.apple\.com)?/([A-Za-z]{2})(?:[/?#]|$)""", RegexOption.IGNORE_CASE)

    /** The storefront of the redirect `music.apple.com/` answers by IP («https://music.apple.com/us/new» → «us»); null otherwise. */
    fun appleStorefront(location: String?): String? =
        location?.trim()?.let { STOREFRONT.find(it)?.groupValues?.get(1) }?.let(::normalize)
}
