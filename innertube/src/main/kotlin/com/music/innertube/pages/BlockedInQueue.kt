package com.music.innertube.pages

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal const val BLOCKED_IN_QUEUE_FIELDS = "queueDatas.content.playlistPanelVideoRenderer(videoId,unplayableText)"

/** The ids that carry YouTube's «cannot be played» text in a masked `get_queue` answer; null when it answered about no song. Pure. */
fun readBlockedInQueue(json: String): Set<String>? {
    val rows = Json.parseToJsonElement(json).jsonObject["queueDatas"]?.jsonArray ?: return null
    return rows.mapNotNullTo(LinkedHashSet()) { row ->
        val song = row.jsonObject["content"]?.jsonObject?.get("playlistPanelVideoRenderer")?.jsonObject ?: return@mapNotNullTo null
        if ("unplayableText" !in song) null else song["videoId"]?.jsonPrimitive?.contentOrNull
    }
}
