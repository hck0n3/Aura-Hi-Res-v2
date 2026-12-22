package iad1tya.echo.music.dislike

import org.json.JSONArray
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
    val step: Step = Step.TAKEN,
    /** Songs and albums an earlier undo gave back in Aura that the account may still lack: sent by the next undo even if liked here. */
    val owed: Set<String> = emptySet(),
    /** Taken with no account, or from one signed out since: its undo only gives back in Aura (rows 834, 835). */
    val localOnly: Boolean = false,
) {
    /** How far the undo got, saved so one cut short (app killed, no network) goes on where it was. */
    enum class Step {
        /** Hidden, not undone. */
        TAKEN,

        /** Undo asked for: nothing given back yet. */
        UNDOING,

        /** Only what was really taken is left in the record; it is being given back in Aura. */
        RESTORING,

        /** Back in Aura; what is left in the record still has to reach the account. */
        SENDING,
    }

    /**
     * A second «No recomendar» finds nothing left to take: it adds to the first record and never empties it. A record whose
     * undo already gave everything back in Aura is over: the new one replaces it, and only what it still owed the account stays.
     */
    operator fun plus(newer: ArtistDropRecord): ArtistDropRecord {
        val unsent = if (step == Step.RESTORING || step == Step.SENDING) songs.keys + albums.keys else emptySet()
        val base = if (step == Step.SENDING) newer
        else ArtistDropRecord(songs + newer.songs, albums + newer.albums, followed || newer.followed, localOnly = localOnly || newer.localOnly)
        return base.copy(owed = owed + unsent)
    }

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
                    ArtistDropRecord(o.optJSONObject("songs").toDates(), o.optJSONObject("albums").toDates(), o.optBoolean("followed"), o.toStep(), o.toOwed(), o.optBoolean("localOnly"))
                }
            }.getOrDefault(emptyMap())
        }

        fun encodeAll(records: Map<String, ArtistDropRecord>): String = JSONObject().also { root ->
            records.forEach { (artistId, r) ->
                root.put(
                    artistId,
                    JSONObject().put("songs", r.songs.toJson()).put("albums", r.albums.toJson()).put("followed", r.followed).put("step", r.step.name)
                        .put("owed", JSONArray(r.owed.toList())).put("localOnly", r.localOnly),
                )
            }
        }.toString()

        private fun Map<String, LocalDateTime?>.toJson() = JSONObject().also { o -> forEach { (id, at) -> o.put(id, at?.toString().orEmpty()) } }

        private fun JSONObject.toStep(): Step = runCatching { Step.valueOf(optString("step")) }.getOrDefault(Step.TAKEN)

        private fun JSONObject.toOwed(): Set<String> =
            optJSONArray("owed")?.let { a -> (0 until a.length()).mapTo(LinkedHashSet()) { a.optString(it) } }.orEmpty()

        private fun JSONObject?.toDates(): Map<String, LocalDateTime?> =
            this?.keys()?.asSequence()?.associateWith { id -> runCatching { LocalDateTime.parse(optString(id)) }.getOrNull() }.orEmpty()
    }
}
