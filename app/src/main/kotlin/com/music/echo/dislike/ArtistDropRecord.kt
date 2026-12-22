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
    /** The account it was taken from ([iad1tya.echo.music.utils.AccountPush.accountTag]); null = signed out. */
    val account: String? = null,
    /** Songs, albums and [FOLLOW] taken from ANOTHER account before: they only come back in Aura (rows 834, 835). */
    val local: Set<String> = emptySet(),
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
        val sameAccount = sameAccount(account, newer.account)
        val unsent = if (step == Step.RESTORING || step == Step.SENDING) songs.keys + albums.keys - local else emptySet()
        val base = if (step == Step.SENDING) newer
        else newer.copy(songs = songs + newer.songs, albums = albums + newer.albums, followed = followed || newer.followed)
        val others = if (step == Step.SENDING) emptySet() else if (sameAccount) local else ids()
        // The same account seen before its own id was loaded: keep the tag that has it.
        val tag = if (sameAccount && account != null && newer.account?.substringAfter('|', "").isNullOrEmpty()) account else newer.account
        return base.copy(step = Step.TAKEN, account = tag, owed = if (sameAccount) owed + unsent else emptySet(), local = others - newer.ids())
    }

    private fun ids(): Set<String> = songs.keys + albums.keys + (if (followed) setOf(FOLLOW) else emptySet())

    val isEmpty: Boolean get() = songs.isEmpty() && albums.isEmpty() && !followed

    /** The part that may be sent to the account signed in now ([current]): only what was taken from that same account. */
    fun sendableTo(current: String?): ArtistDropRecord =
        if (current == null || account == null || !sameAccount(current, account)) ArtistDropRecord()
        else copy(songs = songs - local, albums = albums - local, followed = followed && FOLLOW !in local, owed = emptySet(), local = emptySet())

    /** What the undo likes and saves again: never something the user has hidden on its own meanwhile. */
    fun restorable(disliked: DislikeStore.Disliked): ArtistDropRecord =
        copy(songs = songs.filterKeys { it !in disliked.songs }, albums = albums.filterKeys { it !in disliked.albums })

    companion object {
        /** The follow inside [local]. No song or album id looks like it. */
        const val FOLLOW = "follow"

        /**
         * Two [iad1tya.echo.music.utils.AccountPush.accountTag]s of one account: by the account's own id when both have it (it
         * survives signing out and in again), else by the sign-in.
         */
        fun sameAccount(a: String?, b: String?): Boolean {
            if (a == null || b == null) return a == b
            val idA = a.substringAfter('|', "")
            val idB = b.substringAfter('|', "")
            return if (idA.isNotEmpty() && idB.isNotEmpty()) idA == idB else a.substringBefore('|') == b.substringBefore('|')
        }

        /** Is everything stored of the account ([signIn], [accountId]) already in its [tag]? */
        fun accountLoaded(tag: String?, signIn: Boolean, accountId: Boolean): Boolean =
            !signIn || (tag != null && (!accountId || tag.substringAfter('|', "").isNotEmpty()))

        fun decodeAll(json: String?): Map<String, ArtistDropRecord> {
            if (json.isNullOrBlank()) return emptyMap()
            val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyMap()
            // One bad entry is skipped; the others are still good.
            return root.keys().asSequence().mapNotNull { artistId ->
                runCatching { artistId to root.getJSONObject(artistId).toRecord() }.getOrNull()
            }.toMap()
        }

        fun encodeAll(records: Map<String, ArtistDropRecord>): String = JSONObject().also { root ->
            records.forEach { (artistId, r) ->
                root.put(
                    artistId,
                    JSONObject().put("songs", r.songs.toJson()).put("albums", r.albums.toJson()).put("followed", r.followed).put("step", r.step.name)
                        .put("owed", JSONArray(r.owed.toList()))
                        .put("account", r.account.orEmpty()).put("local", JSONArray(r.local.toList())),
                )
            }
        }.toString()

        private fun Map<String, LocalDateTime?>.toJson() = JSONObject().also { o -> forEach { (id, at) -> o.put(id, at?.toString().orEmpty()) } }

        private fun JSONObject.toStep(): Step = runCatching { Step.valueOf(optString("step")) }.getOrDefault(Step.TAKEN)

        private fun JSONObject.toRecord() = ArtistDropRecord(
            songs = optJSONObject("songs").toDates(),
            albums = optJSONObject("albums").toDates(),
            followed = optBoolean("followed"),
            step = toStep(),
            owed = toIds("owed"),
            account = optString("account").ifBlank { null },
            local = toIds("local"),
        )

        private fun JSONObject.toIds(name: String): Set<String> =
            optJSONArray(name)?.let { a -> (0 until a.length()).mapTo(LinkedHashSet()) { a.optString(it) } }.orEmpty()

        private fun JSONObject?.toDates(): Map<String, LocalDateTime?> =
            this?.keys()?.asSequence()?.associateWith { id -> runCatching { LocalDateTime.parse(optString(id)) }.getOrNull() }.orEmpty()
    }
}
