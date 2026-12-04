package iad1tya.echo.music.reco

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Pure parsing and weighting for the ListenBrainz taste import ([ListenBrainzTasteSource]). No Android, no network:
 * every function takes a response body and returns an empty/null result on any unexpected shape, never throws.
 *
 * Shapes read (listenbrainz-server, `listenbrainz/webserver/views/api.py`, `stats_api.py`, `feedback_api.py`):
 * - `GET /1/validate-token` → `{"valid": true, "user_name": "…"}`
 * - `GET /1/stats/user/{user}/artists` → `{"payload": {"artists": [{"artist_name": "…", "listen_count": N}]}}`;
 *   HTTP 204 with an empty body while the user's statistics are not calculated yet
 * - `GET /1/feedback/user/{user}/get-feedback?score=1&metadata=true` →
 *   `{"feedback": [{"score": 1, "track_metadata": {"artist_name": "…"}}]}`
 */
object ListenBrainzTaste {
    /** Weight of the user's single most-listened artist; the rest scale down by relative listen count. */
    const val ARTIST_SEED = 0.5

    /** Weight added per loved recording for that recording's artist (accumulates; capped later by the engine). */
    const val LOVED_SEED = 0.4

    private val json = Json { ignoreUnknownKeys = true }

    private fun root(body: String): JsonObject? =
        runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()

    /** The user name a valid token belongs to, or null when the token is invalid or the body is not the expected one. */
    fun parseUserName(body: String): String? = runCatching {
        val obj = root(body) ?: return null
        if (obj["valid"]?.jsonPrimitive?.booleanOrNull != true) return null
        obj["user_name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** (artistName, listenCount) pairs from a user top-artists answer; entries without a name or count are dropped. */
    fun parseTopArtists(body: String): List<Pair<String, Int>> = runCatching {
        val artists = root(body)?.get("payload")?.jsonObject?.get("artists")?.jsonArray ?: return emptyList()
        artists.mapNotNull { element ->
            runCatching {
                val a = element.jsonObject
                val name = a["artist_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val count = a["listen_count"]?.jsonPrimitive?.intOrNull
                if (name.isEmpty() || count == null) null else name to count
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    /** One artist name per loved recording (score 1) that came with its metadata; duplicates kept on purpose. */
    fun parseLovedArtists(body: String): List<String> = runCatching {
        val feedback = root(body)?.get("feedback")?.jsonArray ?: return emptyList()
        feedback.mapNotNull { element ->
            runCatching {
                val f = element.jsonObject
                if (f["score"]?.jsonPrimitive?.intOrNull != 1) null
                else f["track_metadata"]?.jsonObject?.get("artist_name")?.jsonPrimitive?.contentOrNull?.trim()
                    ?.takeIf { it.isNotEmpty() }
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    /**
     * The `lowercased-artist-name -> weight` map [AffinityEngine.buildProfile] takes as `externalArtistWeights`: the
     * most-listened artist gets [ARTIST_SEED], the rest scale by their share of its listen count, and each loved
     * recording stacks [LOVED_SEED] onto its artist. Same shape as the removed Last.fm import.
     */
    fun weights(top: List<Pair<String, Int>>, loved: List<String>): Map<String, Double> {
        val weights = HashMap<String, Double>()
        val maxCount = top.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: 1
        top.forEach { (name, count) ->
            val key = name.trim().lowercase()
            if (key.isNotBlank() && count > 0) {
                weights.merge(key, ARTIST_SEED * (count.toDouble() / maxCount), Double::plus)
            }
        }
        loved.forEach { name ->
            val key = name.trim().lowercase()
            if (key.isNotBlank()) weights.merge(key, LOVED_SEED, Double::plus)
        }
        return weights
    }

    /**
     * Whether a run must stop making requests after this answer: HTTP 429 (limit exceeded), or the server said
     * through `X-RateLimit-Remaining` that no request is left in the current window.
     */
    fun rateLimited(code: Int, remainingHeader: String?): Boolean =
        code == 429 || remainingHeader?.trim()?.toIntOrNull() == 0
}
