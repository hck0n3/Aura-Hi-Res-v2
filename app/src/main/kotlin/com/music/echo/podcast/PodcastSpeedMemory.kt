package iad1tya.echo.music.podcast

import org.json.JSONObject

/**
 * Owner 2026-12-21 («velocidad recordada por podcast»): each podcast show keeps the speed it was last listened at, and
 * music gets its own speed back after the episodes. A podcast episode is the only queue item whose id is its direct
 * audio URL ([PodcastEpisode.toMediaMetadata]); its show is the item's first artist name.
 */
object PodcastSpeedMemory {

    /**
     * A live radio station also plays by its stream URL (feature/radio RadioStation.toMediaMetadata) but has no length
     * (duration -1): only an item with a URL id and a known length counts as an episode.
     */
    fun isPodcastId(mediaId: String?, durationSec: Int): Boolean =
        durationSec > 0 && mediaId != null &&
            (mediaId.startsWith("http://", ignoreCase = true) || mediaId.startsWith("https://", ignoreCase = true))

    /** The key a show's speed is stored under: its name, trimmed and lower-cased. Null when the show has no name. */
    fun showKey(showName: String?): String? = showName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    /** What to do on a song change: [speed] to set (null = leave the speed alone) and the music [baseline] to keep. */
    data class Decision(val speed: Float?, val baseline: Float?)

    /**
     * [userSpeed] is the user's own speed now (never a stretch the DJ transition set); [baseline] is the music speed
     * remembered when the episodes began (null while music plays). [locked] = «Modo Fidelidad» or a Listen Together
     * room, which own the tempo: nothing changes then.
     */
    fun decide(isPodcast: Boolean, savedSpeed: Float?, userSpeed: Float, baseline: Float?, locked: Boolean): Decision {
        if (locked) return Decision(null, baseline)
        if (isPodcast) {
            val music = baseline ?: userSpeed
            val target = savedSpeed ?: music
            return Decision(target.takeIf { it != userSpeed }, music)
        }
        if (baseline == null) return Decision(null, null)
        return Decision(baseline.takeIf { it != userSpeed }, null)
    }

    /** Speeds the Tempo dialog can set (0.25× to 2.0×); anything else read back is a broken entry. */
    private fun plausible(speed: Double): Boolean = speed in 0.25..2.0

    fun parse(json: String?): Map<String, Float> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val o = JSONObject(json)
            o.keys().asSequence().mapNotNull { k ->
                o.optDouble(k, Double.NaN).takeIf { plausible(it) }?.let { k to it.toFloat() }
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    /** [current] with [showKey] at [speed]; 1.0 is kept too, so a show set back to 1.0× does not take the music speed. */
    fun withSpeed(current: Map<String, Float>, showKey: String, speed: Float): Map<String, Float> =
        current + (showKey to speed)

    fun toJson(map: Map<String, Float>): String =
        JSONObject().apply { map.forEach { (k, v) -> put(k, v.toDouble()) } }.toString()
}
