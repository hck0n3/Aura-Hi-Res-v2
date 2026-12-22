package iad1tya.echo.music.dislike

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.constants.ArtistDropRecordsKey
import iad1tya.echo.music.constants.DataSyncIdKey
import iad1tya.echo.music.constants.DislikedItemsKey
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "No me gusta" store: remembers the songs, artists, albums and playlists the user explicitly disliked,
 * so they are skipped during playback and filtered out of every recommendation surface — the algorithm
 * stops surfacing them. Persisted as a small JSON object of id sets.
 */
@Singleton
class DislikeStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    data class Disliked(
        val songs: Set<String> = emptySet(),
        val artists: Set<String> = emptySet(),
        val albums: Set<String> = emptySet(),
        val playlists: Set<String> = emptySet(),
        // Graded "Menos de esto" ("show less"): a MILD demotion, not a hard drop. Kept separate from the
        // hard-dislike sets above so the algorithm can nudge these later without ever removing them.
        val softSongs: Set<String> = emptySet(),
        val softArtists: Set<String> = emptySet(),
        // Owner 2026-12-15 («No me gusta» blocks the SONG): disliked song id → its same-song key (NoRepeatKey.versionOf), so the
        // same song under another link (its video, a remaster, a re-upload) is blocked too; a live or remix version is not.
        val songKeys: Map<String, String> = emptyMap(),
    ) {
        private val keySet: Set<String> by lazy { songKeys.values.toHashSet() }

        /** The song [id] is disliked, or — when its [title] and [artist] are known — the same song under another id is. */
        fun songDisliked(id: String?, title: String?, artist: String?): Boolean =
            (id != null && id in songs) ||
                (keySet.isNotEmpty() && sameSongKey(title, artist)?.let { it in keySet } == true)

        val isEmpty: Boolean get() = songs.isEmpty() && artists.isEmpty() && albums.isEmpty() && playlists.isEmpty() &&
            softSongs.isEmpty() && softArtists.isEmpty()
    }

    /** Live disliked sets. */
    val disliked: Flow<Disliked> = context.dataStore.data.map { parse(it[DislikedItemsKey]) }

    suspend fun snapshot(): Disliked = parse(context.dataStore.get(DislikedItemsKey, ""))

    suspend fun dislikeSong(id: String, title: String? = null, artist: String? = null) = mutate {
        val key = sameSongKey(title, artist)
        it.copy(songs = it.songs + id, songKeys = if (key == null) it.songKeys else it.songKeys + (id to key))
    }
    suspend fun undislikeSong(id: String) = mutate { it.copy(songs = it.songs - id, songKeys = it.songKeys - id) }

    /** Undo from a song blocked as the same song under another id: every disliked id with that key is lifted too. */
    suspend fun undislikeSameSong(id: String, title: String?, artist: String?) = mutate { d ->
        val key = sameSongKey(title, artist)
        val ids = setOf(id) + d.songKeys.filterValues { key != null && it == key }.keys
        d.copy(songs = d.songs - ids, songKeys = d.songKeys - ids)
    }

    /** Keys for dislikes stored without one (before 2026-12-15, or from another device): [lookup] gives title and artist. */
    suspend fun fillMissingKeys(lookup: suspend (List<String>) -> Map<String, Pair<String, String?>>) {
        val missing = snapshot().let { d -> d.songs.filter { it !in d.songKeys } }
        if (missing.isEmpty()) return
        val found = lookup(missing).mapNotNull { (id, ta) -> sameSongKey(ta.first, ta.second)?.let { id to it } }.toMap()
        if (found.isEmpty()) return
        mutate { d -> d.copy(songKeys = d.songKeys + found.filterKeys { it in d.songs && it !in d.songKeys }) }
    }
    suspend fun dislikeArtist(id: String) = mutate { it.copy(artists = it.artists + id) }
    suspend fun undislikeArtist(id: String) = mutate { it.copy(artists = it.artists - id) }
    suspend fun dislikeAlbum(id: String) = mutate { it.copy(albums = it.albums + id) }
    suspend fun undislikeAlbum(id: String) = mutate { it.copy(albums = it.albums - id) }
    suspend fun dislikePlaylist(id: String) = mutate { it.copy(playlists = it.playlists + id) }
    suspend fun undislikePlaylist(id: String) = mutate { it.copy(playlists = it.playlists - id) }

    // "Menos de esto" — graded negative feedback (a mild demotion between a weak skip and the hard dislike).
    suspend fun softDislikeSong(id: String) = mutate { it.copy(softSongs = it.softSongs + id) }
    suspend fun undoSoftDislikeSong(id: String) = mutate { it.copy(softSongs = it.softSongs - id) }
    suspend fun softDislikeArtist(id: String) = mutate { it.copy(softArtists = it.softArtists + id) }
    suspend fun undoSoftDislikeArtist(id: String) = mutate { it.copy(softArtists = it.softArtists - id) }

    /** «Menos de esto»: the song and its primary artist in ONE edit, so a cancelled caller never keeps only half. */
    suspend fun softDislikeSongAndArtist(songId: String, artistKey: String?) = mutate {
        it.copy(softSongs = it.softSongs + songId, softArtists = if (artistKey == null) it.softArtists else it.softArtists + artistKey)
    }

    /**
     * Row 1605 (owner 2026-12-17: «que lo guarde … en las copias de seguridad para que así no se lo vuelva a recomendar»): a
     * restored backup's hidden lists join this device's — never replace them, so a restore never brings anything back.
     */
    suspend fun backupJson(): String? = snapshot().takeUnless { it.isEmpty && it.songKeys.isEmpty() }?.let { toJson(it) }

    suspend fun mergeFromBackup(json: String) {
        val restored = parse(json)
        mutate { live ->
            Disliked(
                songs = live.songs + restored.songs,
                artists = live.artists + restored.artists,
                albums = live.albums + restored.albums,
                playlists = live.playlists + restored.playlists,
                softSongs = live.softSongs + restored.softSongs,
                softArtists = live.softArtists + restored.softArtists,
                songKeys = restored.songKeys + live.songKeys,
            )
        }
    }

    /** Row 2010: what is stored of the account; `YouTube` gets it a moment after the app opens. */
    suspend fun hasStoredSignIn(): Boolean = context.dataStore.get(InnerTubeCookieKey, "").isNotBlank()

    suspend fun hasStoredAccountId(): Boolean = context.dataStore.get(DataSyncIdKey, "").substringBefore("||").isNotBlank()

    /** Row 2010: what «No recomendar» took from each artist, for its undo. On this device only. */
    suspend fun artistDrops(): Map<String, ArtistDropRecord> = ArtistDropRecord.decodeAll(context.dataStore.get(ArtistDropRecordsKey, ""))

    /** Songs an undo is giving back that may not have reached the account yet: a sync must not read them as unliked there. */
    suspend fun songsBeingRestored(): Set<String> =
        artistDrops().values.filter { it.step != ArtistDropRecord.Step.TAKEN }.flatMapTo(HashSet()) { it.songs.keys }

    /** These songs are no longer taken as «the account had them» by the likes sync (SyncUtils). */
    fun forgetLikedOnAccount(songIds: Set<String>) = iad1tya.echo.music.utils.SyncUtils.forgetLikedOnAccount(context, songIds)

    /** [change] gets the artist's record (null = none) and returns the one to keep (null = forget it). */
    suspend fun editArtistDrop(artistId: String, change: (ArtistDropRecord?) -> ArtistDropRecord?) {
        context.dataStore.edit { prefs -> prefs.changeArtistDrop(artistId, change) }
    }

    /** The undo's first step, in ONE edit: the artist is recommended again and what it lost is marked to come back. */
    suspend fun startArtistUndo(artistId: String) {
        context.dataStore.edit { prefs ->
            val d = parse(prefs[DislikedItemsKey])
            prefs[DislikedItemsKey] = toJson(d.copy(artists = d.artists - artistId))
            prefs.changeArtistDrop(artistId) { if (it?.step == ArtistDropRecord.Step.TAKEN) it.copy(step = ArtistDropRecord.Step.UNDOING) else it }
        }
    }

    private fun MutablePreferences.changeArtistDrop(artistId: String, change: (ArtistDropRecord?) -> ArtistDropRecord?) {
        val all = ArtistDropRecord.decodeAll(this[ArtistDropRecordsKey])
        val changed = change(all[artistId])
        if (changed == all[artistId]) return
        this[ArtistDropRecordsKey] = ArtistDropRecord.encodeAll(if (changed == null) all - artistId else all + (artistId to changed))
    }

    private suspend fun mutate(block: (Disliked) -> Disliked) {
        context.dataStore.edit { prefs ->
            prefs[DislikedItemsKey] = toJson(block(parse(prefs[DislikedItemsKey])))
        }
    }

    private fun parse(s: String?): Disliked {
        if (s.isNullOrBlank()) return Disliked()
        return runCatching {
            val o = JSONObject(s)
            Disliked(
                songs = o.optJSONArray("songs").toStringSet(),
                artists = o.optJSONArray("artists").toStringSet(),
                albums = o.optJSONArray("albums").toStringSet(),
                playlists = o.optJSONArray("playlists").toStringSet(),
                // Backward-compatible: old blobs without these keys → optJSONArray returns null → empty set.
                softSongs = o.optJSONArray("softSongs").toStringSet(),
                softArtists = o.optJSONArray("softArtists").toStringSet(),
                songKeys = o.optJSONObject("songKeys")?.let { keys ->
                    keys.keys().asSequence().mapNotNull { id -> keys.optString(id).takeIf { it.isNotBlank() }?.let { id to it } }.toMap()
                }.orEmpty(),
            )
        }.getOrDefault(Disliked())
    }

    private fun toJson(d: Disliked): String = JSONObject()
        .put("songs", JSONArray(d.songs.toList()))
        .put("artists", JSONArray(d.artists.toList()))
        .put("albums", JSONArray(d.albums.toList()))
        .put("playlists", JSONArray(d.playlists.toList()))
        .put("softSongs", JSONArray(d.softSongs.toList()))
        .put("softArtists", JSONArray(d.softArtists.toList()))
        .put("songKeys", JSONObject(d.songKeys))
        .toString()

    companion object {
        /** The same-song key, only with a title AND an artist (a bare title would match other artists' songs). */
        fun sameSongKey(title: String?, artist: String?): String? =
            if (title.isNullOrBlank() || artist.isNullOrBlank()) null else iad1tya.echo.music.playback.NoRepeatKey.versionOf(title, artist)
    }

    private fun JSONArray?.toStringSet(): Set<String> {
        if (this == null) return emptySet()
        return (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotBlank() } }.toSet()
    }
}
