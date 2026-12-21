package com.music.innertube.models

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** One chapter of a long video: its title and where it starts. */
data class VideoChapter(val title: String, val startSeconds: Int)

/**
 * Owner 2026-12-21 («capítulos en vídeos y mezclas largas»): the chapter list YouTube's WEB `next` answer carries in its
 * «engagement-panel-macro-markers-description-chapters» panel.
 * Adapted from PipePipeExtractor@78e6f0d `YoutubeStreamExtractor.getStreamSegments` (GPL-3.0).
 */
object VideoChapters {
    private const val PANEL = "engagement-panel-macro-markers-description-chapters"

    /** The chapters in [next], in order, without any that start past [durationSeconds]; empty when there are none. */
    fun parse(next: JsonElement, durationSeconds: Int? = null): List<VideoChapter> {
        val panels = (next as? JsonObject)?.get("engagementPanels") as? JsonArray ?: return emptyList()
        val items = panels.asSequence()
            .mapNotNull { (it as? JsonObject)?.obj("engagementPanelSectionListRenderer") }
            .firstOrNull { it.str("panelIdentifier") == PANEL }
            ?.obj("content")?.obj("macroMarkersListRenderer")
            ?.get("contents") as? JsonArray ?: return emptyList()
        val out = ArrayList<VideoChapter>()
        for (item in items) {
            val renderer = (item as? JsonObject)?.obj("macroMarkersListItemRenderer") ?: continue
            val start = renderer.obj("onTap")?.obj("watchEndpoint")?.get("startTimeSeconds")
                ?.let { runCatching { it.jsonPrimitive.intOrNull }.getOrNull() } ?: continue
            if (durationSeconds != null && durationSeconds > 0 && start > durationSeconds) break
            val title = text(renderer.obj("title"))?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            if (out.isNotEmpty() && start <= out.last().startSeconds) continue
            out += VideoChapter(title, start)
        }
        // A single «chapter» is not a chapter list.
        return if (out.size >= 2) out else emptyList()
    }

    private fun text(o: JsonObject?): String? {
        o ?: return null
        o.str("simpleText")?.let { return it }
        val runs = o["runs"] as? JsonArray ?: return null
        return runs.mapNotNull { (it as? JsonObject)?.str("text") }.joinToString("").takeIf { it.isNotEmpty() }
    }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.str(key: String): String? = runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()
}
