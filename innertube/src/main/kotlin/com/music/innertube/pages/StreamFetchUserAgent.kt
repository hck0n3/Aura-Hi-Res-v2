package com.music.innertube.pages

import com.music.innertube.models.YouTubeClient

/**
 * Row 1491 (owner 2026-12-16, «hay cosas que ahora no me reproduce… a toda costa»): the User-Agent the byte fetch (and the
 * link check before it) sends for a googlevideo link, picked from the client the link names in `c=` / `cver=`.
 *
 * Every `c=VISIONOS` link Aura plays is minted by the extractor (PipePipe, then BravePipe), which asks /player with its own
 * app agent, `com.google.visionos.youtube/<cver>(<device>; U; CPU visionOS <os> like Mac OS X; <country>)`
 * (YoutubeParsingHelper.getVisionOsUserAgent, read in PipePipeExtractor bba8d84453/78e6f0d162 and BravePipeExtractor 991b158fee/405cae1209, the
 * versions Aura pins). Aura used to fetch those links with the Safari agent of its own unused VISIONOS 0.1 client. The agent
 * is now read from the extractor that minted the link — the one whose agent names the link's `cver` (PipePipe 1.02, BravePipe
 * 1.04) — as BitChord does (PlayerClient.forStreamUrl). When no extractor matches, no agent is forced: the request keeps
 * OkHttp's own, which is what SimpMusic's player sends for these very links (Media3ServiceModule: OkHttpDataSource with no
 * User-Agent).
 */
object StreamFetchUserAgent {

    /** The extractor's visionOS agent for a link minted with client version [cver]; null when none of them minted it. */
    fun visionOs(cver: String?): String? {
        if (cver.isNullOrBlank()) return null
        val prefix = "com.google.visionos.youtube/$cver("
        return extractorVisionOsAgents().firstOrNull { it.startsWith(prefix) }
    }

    private fun extractorVisionOsAgents(): List<String> = listOfNotNull(
        runCatching {
            dev.maxrave.pipepipe.extractor.services.youtube.YoutubeParsingHelper.getVisionOsUserAgent(
                dev.maxrave.pipepipe.extractor.NewPipe.getPreferredLocalization(),
            )
        }.getOrNull(),
        runCatching {
            org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.getVisionOsUserAgent(
                org.schabi.newpipe.extractor.NewPipe.getPreferredLocalization(),
            )
        }.getOrNull(),
    )

    /**
     * The audio player's choice (MusicService's audio client), shared with the link check so both send the same agent.
     * Null = send no agent of Aura's own. Only VISIONOS changed (row 1491); every other branch is the one the audio
     * client always had.
     */
    fun forAudio(c: String, cver: String?): String? = when {
        // Row 1543: the WEB_REMIX last resort's link, fetched with WEB_REMIX's own agent, as InnerTubeX does
        // (InnerTubeExtractor.buildHeaders: the client's userAgent for WEB_REMIX media).
        c.equals("WEB_REMIX", true) -> YouTubeClient.WEB_REMIX.userAgent
        c.startsWith("WEB", true) -> YouTubeClient.USER_AGENT_WEB
        c.startsWith("TV", true) -> YouTubeClient.TVHTML5.userAgent
        c.startsWith("IOS", true) -> YouTubeClient.IOS.userAgent
        c.startsWith("VISIONOS", true) -> visionOs(cver)
        c.startsWith("ANDROID_VR", true) -> YouTubeClient.ANDROID_VR_NO_AUTH.userAgent
        c.startsWith("ANDROID", true) -> YouTubeClient.MOBILE.userAgent
        else -> YouTubeClient.ANDROID_VR_NO_AUTH.userAgent
    }
}
