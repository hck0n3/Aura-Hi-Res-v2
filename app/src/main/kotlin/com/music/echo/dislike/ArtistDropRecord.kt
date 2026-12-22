package iad1tya.echo.music.dislike

import org.json.JSONObject
import java.time.LocalDateTime

/**
 * Row 2010 (owner 2026-12-22): what one «No recomendar» took away from an artist, so its undo can put it back: the liked songs
 * and saved albums (id → when it was liked / saved, null when unknown) and whether the artist was followed. Pure.
 */
data class ArtistDropRecord(
    val songs: Map<String, LocalDateTime?> = emptyMap(),
    val albums: Map<String, LocalDateTime?> = emptyMap(),
    val followed: Boolean = false,
) {
    /** A second «No recomendar» finds nothing left to take: it adds to the first record and never empties it. */
    operator fun plus(newer: ArtistDropRecord) =
        ArtistDropRecord(songs + newer.songs, albums + newer.albums, followed || newer.followed)

    /** What the undo likes and saves again: never something the user has hidden on its own meanwhile. */
    fun restorable(disliked: DislikeStore.Disliked): ArtistDropRecord =
        copy(songs = songs.filterKeys { it !in disliked.songs }, albums = albums.filterKeys { it !in disliked.albums })

    companion object {
        fun decodeAll(json: String?): Map<String, ArtistDropRecord> {
            if (json.isNullOrBlank()) return emptyMap()
            return runCatching {
                val root = JSONObject(json)
                root.keys().asSequence().associateWith { artistId ->
                    val o = root.getJSONObject(artistId)
                    ArtistDropRecord(o.optJSONObject("songs").toDates(), o.optJSONObject("albums").toDates(), o.optBoolean("followed"))
                }
            }.getOrDefault(emptyMap())
        }

        fun encodeAll(records: Map<String, ArtistDropRecord>): String = JSONObject().also { root ->
            records.forEach { (artistId, r) ->
                root.put(
                    artistId,
                    JSONObject().put("songs", r.songs.toJson()).put("albums", r.albums.toJson()).put("followed", r.followed),
                )
            }
        }.toString()

        private fun Map<String, LocalDateTime?>.toJson() = JSONObject().also { o -> forEach { (id, at) -> o.put(id, at?.toString().orEmpty()) } }

        private fun JSONObject?.toDates(): Map<String, LocalDateTime?> =
            this?.keys()?.asSequence()?.associateWith { id -> runCatching { LocalDateTime.parse(optString(id)) }.getOrNull() }.orEmpty()
    }
}
