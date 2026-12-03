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
        suspend fun internet(): String?
        fun locale(): String?
    }

    const val FALLBACK = "us"

    /** A two-letter ISO country code, lowercase; null for anything else. */
    fun normalize(raw: String?): String? =
        raw?.trim()?.lowercase(Locale.ROOT)?.takeIf { code -> code.length == 2 && code.all { it in 'a'..'z' } }

    suspend fun resolve(sources: Sources): String =
        normalize(sources.explicit())
            ?: normalize(sources.network())
            ?: normalize(sources.sim())
            ?: normalize(sources.internet())
            ?: normalize(sources.locale())
            ?: FALLBACK

    /**
     * What the internet source remembers: the last storefront seen ([country] at [seenAtMs], kept on disk) and when asking last
     * failed ([failedAtMs], memory only). The source answers [country] however old it is: a failed ask must not fall back to the
     * system region (a TV waking before its Wi-Fi is up would get «es» again, and the day's charts saved under it).
     */
    data class InternetMemory(val country: String? = null, val seenAtMs: Long = 0L, val failedAtMs: Long? = null)

    /** Ask again only when there is no country younger than [ttlMs] and no ask failed in the last [retryMs]. */
    fun shouldAsk(memory: InternetMemory, nowMs: Long, ttlMs: Long, retryMs: Long): Boolean {
        val fresh = memory.country != null && nowMs - memory.seenAtMs in 0L until ttlMs
        val failedRecently = memory.failedAtMs?.let { nowMs - it in 0L until retryMs } == true
        return !fresh && !failedRecently
    }

    /** After an ask ([answer] null = failed): a new country replaces the old one; a failure keeps the last country and is dated. */
    fun afterAsk(memory: InternetMemory, answer: String?, nowMs: Long): InternetMemory =
        normalize(answer)?.let { InternetMemory(it, nowMs) } ?: memory.copy(failedAtMs = nowMs)

    private val STOREFRONT = Regex("""^(?:https?://music\.apple\.com)?/([A-Za-z]{2})(?:[/?#]|$)""", RegexOption.IGNORE_CASE)

    /** The storefront of the redirect `music.apple.com/` answers by IP («https://music.apple.com/us/new» → «us»); null otherwise. */
    fun appleStorefront(location: String?): String? =
        location?.trim()?.let { STOREFRONT.find(it)?.groupValues?.get(1) }?.let(::normalize)
}
