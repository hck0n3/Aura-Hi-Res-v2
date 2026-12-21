

package iad1tya.echo.music.lyrics

import iad1tya.echo.music.constants.PreferredLyricsProvider


object LyricsProviderRegistry {
    private val providerMap = mapOf(
        "YouLyPlus"       to YouLyPlusLyricsProvider,
        "Paxsenix"        to PaxSenixLyricsProvider,
        "BetterLyrics"    to BetterLyricsProvider,
        "SimpMusic"       to SimpMusicLyricsProvider,
        "LrcLib"          to LrcLibLyricsProvider,
        "Kugou"           to KuGouLyricsProvider,
        "Spotify"         to SpotifyLyricsProvider,
        "YouTubeSubtitle" to YouTubeSubtitleLyricsProvider,
        "YouTubeMusic"    to YouTubeLyricsProvider,
        "Unison"          to UnisonLyricsProvider,
        "Limusic"         to LimusicLyricsProvider,
        "Netease"         to NeteaseLyricsProvider,
        "QQMusic"         to QQMusicLyricsProvider,
        "LrcRed"          to LrcRedLyricsProvider,
    )

    val providerNames = providerMap.keys.toList()

    fun getProviderByName(name: String): LyricsProvider? = providerMap[name]

    /**
     * [isEnabled] says which providers will actually be asked (LyricsHelper drops the others); it only decides
     * where a provider missing from the saved order goes.
     */
    fun deserializeProviderOrder(orderString: String, isEnabled: (String) -> Boolean = { true }): List<String> {
        if (orderString.isBlank()) return getDefaultProviderOrder()
        val saved = orderString.split(",").map { it.trim() }.filter { it in providerNames }
        // A provider added after the order was saved would otherwise never be asked. It never goes into the
        // last two enabled entries, which LyricsHelper treats as its lazy last-resort tail.
        val defaultOrder = getDefaultProviderOrder()
        val missing = defaultOrder.filter { it !in saved }
        if (missing.isEmpty()) return saved
        // Row 1190: each goes right after the nearest ENABLED provider ahead of it in the default order, so it keeps
        // its default rank among the providers that are asked. The settings dialog saves the disabled ones and Aura
        // Hi-Res after the enabled ones: anchoring there (a disabled SimpMusic) would have put it in the lazy tail.
        // Only a last-resort provider may go inside the trailing run of enabled last-resort providers.
        val enabled = (saved + missing).filter(isEnabled).toSet()
        val order = saved.toMutableList()
        missing.forEach { name ->
            val enabledAt = order.indices.filter { order[it] in enabled }
            val lastTwo = enabledAt.takeLast(2).firstOrNull() ?: order.size
            val lastResortRun = enabledAt.asReversed()
                .takeWhile { order[it] in LyricsHelper.LAST_RESORT_PROVIDERS }.lastOrNull() ?: order.size
            val limit = if (name in LyricsHelper.LAST_RESORT_PROVIDERS) lastTwo else minOf(lastTwo, lastResortRun)
            val head = order.take(limit)
            val ahead = defaultOrder.take(defaultOrder.indexOf(name)).lastOrNull { it in head && it in enabled }
            // Row 1210: SimpMusic (the owner's priority) and lrc.red lead here too when no enabled provider is ahead of
            // them in the default order (an enabled SimpMusic dragged low keeps lrc.red out of the head).
            val leads = priorityRank(name) <= 1 && defaultOrder.take(defaultOrder.indexOf(name)).none { it in enabled }
            order.add(ahead?.let { head.indexOf(it) + 1 } ?: if (leads) 0 else limit, name)
        }
        return order
    }

    fun serializeProviderOrder(providers: List<String>): String =
        providers.filter { it in providerNames }.joinToString(",")

    /**
     * Row 1210 (owner 2026-12-14): «QUIERO QUE LA PRIORIDAD SEA EL NUEVO PROVEEDOR DE SIMPMUSIC Y LOS DEMÁS DE RESPALDO, PERO
     * LOS DE RESPALDO QUE SEAN PRIMERO LOS DE LETRA POR LETRA Y DE ALLÍ LOS DEMÁS». Row 1790 (owner 2026-12-21: «de primero
     * a SimpMusic y luego los demás de mejor a inferior»): SimpMusic first, then lrc.red, then the other providers whose
     * code can return word timings (read in each: BetterLyrics' TTML, YouLyPlus' syllables, Limusic's words; SimpMusic's
     * richSyncLyrics), then the rest. Paxsenix can return word timings too but stays in the lazy last-resort tail
     * (its endpoint 403s / rate-limits; LyricsHelper only wakes the tail when everything ahead was empty).
     */
    private const val PRIORITY_PROVIDER = "SimpMusic"
    internal val WORD_SYNCED_PROVIDERS = setOf("LrcRed", "BetterLyrics", "YouLyPlus", "Limusic")

    /** Row 1790: the priority provider, SimpMusic — awaited, and its timed lyrics win at once (LyricsProviderRace). */
    internal val priorityProvider: LyricsProvider? get() = providerMap[PRIORITY_PROVIDER]

    /** Row 1790: the priority chain — SimpMusic, then lrc.red (row 1210's priority, kept awaited right behind it). */
    private val priorityChain: List<LyricsProvider> by lazy { listOf(PRIORITY_PROVIDER, "LrcRed").mapNotNull { providerMap[it] } }

    /**
     * Rows 1210/1790: a provider has priority only while it is in the run of the priority chain (SimpMusic, then lrc.red)
     * that HEADS the order the song is searched with (the saved order, minus the providers turned off), as by default. With
     * SimpMusic off, lrc.red heads it alone. If the user dragged another provider first, that drag is respected: they are
     * then normal word-capable backups, ranked by their position.
     */
    internal fun leadsWithPriority(order: List<LyricsProvider>, index: Int): Boolean {
        if (index !in order.indices) return false
        val head = order.take(index + 1)
        return head.all { it in priorityChain } && head == priorityChain.filter { it in head }
    }

    /** Row 1210 (review): the providers that can return word timings — SimpMusic, the group above and Paxsenix (lazy tail). */
    internal val wordCapableProviders: Set<LyricsProvider> by lazy {
        (WORD_SYNCED_PROVIDERS + PRIORITY_PROVIDER + "Paxsenix").mapNotNull { providerMap[it] }.toSet()
    }

    /** [order] with the owner's priority: SimpMusic, lrc.red, the other word-synced providers, the rest; stable within each group. */
    fun applyWordFirstPriority(order: List<String>): List<String> = order.sortedBy(::priorityRank)

    private fun priorityRank(name: String): Int = when (name) {
        PRIORITY_PROVIDER -> 0
        "LrcRed" -> 1
        in WORD_SYNCED_PROVIDERS -> 2
        else -> 3
    }

    /** Row 1210: the one-time migration of a SAVED order (App.kt); which providers are on is not touched. */
    fun wordFirstOrder(orderString: String): String =
        serializeProviderOrder(applyWordFirstPriority(deserializeProviderOrder(orderString)))

    fun getDefaultProviderOrder(): List<String> = listOf(
        // Owner 2026-12-21: SimpMusic first; then lrc.red (row 1190: word-timed TTML for many songs, line-timed for the rest)
        // and the other providers that can return word timings; then the line-synced and plain-text ones. SimpMusic's timed
        // lyrics win at once; among
        // the backups a word-synced result beats a line-synced one, and any SYNCED result an earlier plaintext hit
        // (LyricsProviderRace).
        "SimpMusic",
        "LrcRed",
        "BetterLyrics",
        "YouLyPlus",
        "Limusic",
        "LrcLib",
        "Kugou",
        // Spotify needs a logged-in sp_dc session and its search must resolve the track first, so
        // it sits AFTER the anonymous providers — it only fires when those came back empty (or the
        // user explicitly re-orders it). Kept ahead of the YouTube/last-resort tail because a
        // Spotify hit is the highest-quality synced source when it exists.
        "Spotify",
        "YouTubeSubtitle",
        "YouTubeMusic",
        // Netease / QQ Music (owner 2026-12-01; Limusic, added with them, is a word-synced provider above), right before
        // Paxsenix + Unison, join LyricsHelper's lazy tail and only run when everything else was empty.
        "Netease",
        "QQMusic",
        // Paxsenix next-to-last: its public endpoint 403s / rate-limits often, so it is a
        // last-resort fallback tried only after the reliable providers.
        "Paxsenix",
        // Unison DEAD last: its crowd-sourced DB is currently very sparse (404s for most
        // popular songs), so it is a true final fallback. Being the very last entry also makes
        // it the LAZY last-resort in LyricsHelper (only started when everything ahead of it is
        // empty), so it never slows the common path.
        "Unison",
    )

    fun getOrderedProviders(orderString: String, isEnabled: (String) -> Boolean = { true }): List<LyricsProvider> =
        deserializeProviderOrder(orderString, isEnabled).mapNotNull { getProviderByName(it) }

    
    fun getProviderNameForEnum(enum: PreferredLyricsProvider): String = when (enum) {
        PreferredLyricsProvider.LRCLIB        -> "LrcLib"
        PreferredLyricsProvider.KUGOU         -> "Kugou"
        PreferredLyricsProvider.BETTER_LYRICS -> "BetterLyrics"
        PreferredLyricsProvider.SIMPMUSIC     -> "SimpMusic"
        PreferredLyricsProvider.YOULYPLUS     -> "YouLyPlus"
        PreferredLyricsProvider.PAXSENIX      -> "Paxsenix"
    }

    
    fun getDisplayName(name: String): String = when (name) {
        "YouLyPlus"       -> "YouLyPlus"
        "Paxsenix"        -> "PaxSenix"
        "BetterLyrics"    -> "Better Lyrics"
        "SimpMusic"       -> "SimpMusic"
        "LrcLib"          -> "LrcLib"
        "Kugou"           -> "KuGou"
        "Spotify"         -> "Spotify"
        "YouTubeSubtitle" -> "Aura Hi-Res (subtítulos)"
        "YouTubeMusic"    -> "Aura Hi-Res"
        "Unison"          -> "Unison"
        "Limusic"         -> "Limusic"
        "Netease"         -> "Netease Cloud Music"
        "QQMusic"         -> "QQ Music"
        "LrcRed"          -> "lrc.red"
        else              -> name
    }
}
