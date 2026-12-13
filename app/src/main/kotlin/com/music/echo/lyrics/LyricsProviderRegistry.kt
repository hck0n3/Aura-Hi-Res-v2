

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
            order.add(ahead?.let { head.indexOf(it) + 1 } ?: limit, name)
        }
        return order
    }

    fun serializeProviderOrder(providers: List<String>): String =
        providers.filter { it in providerNames }.joinToString(",")

    fun getDefaultProviderOrder(): List<String> = listOf(
        // Synced-first: LrcLib / BetterLyrics / YouLyPlus usually return timed LRC; hunt window in
        // LyricsHelper prefers any SYNCED result over an earlier plaintext hit.
        "LrcLib",
        "BetterLyrics",
        "YouLyPlus",
        "SimpMusic",
        // lrc.red (owner 2026-12-13, row 1190): word-timed TTML for many songs, line-timed for the rest. Right after
        // the word-synced providers above and ahead of the line-only and plain-text ones below.
        "LrcRed",
        "Kugou",
        // Spotify needs a logged-in sp_dc session and its search must resolve the track first, so
        // it sits AFTER the anonymous providers — it only fires when those came back empty (or the
        // user explicitly re-orders it). Kept ahead of the YouTube/last-resort tail because a
        // Spotify hit is the highest-quality synced source when it exists.
        "Spotify",
        "YouTubeSubtitle",
        "YouTubeMusic",
        // Limusic / Netease / QQ Music (owner 2026-12-01). Limusic is asked with the others; Netease and QQ Music,
        // right before Paxsenix + Unison, join LyricsHelper's lazy tail and only run when everything else was empty.
        "Limusic",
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
