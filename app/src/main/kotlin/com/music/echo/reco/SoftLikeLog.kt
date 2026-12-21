package iad1tya.echo.music.reco

import android.content.Context
import iad1tya.echo.music.applicationScope
import java.io.File
import java.time.Instant
import java.time.ZoneId
import iad1tya.echo.music.utils.dataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Row 1675 (owner 2026-12-18, «Más señales de gusto»): adding a song to a playlist, downloading it, sharing it, opening its
 * lyrics, playing it again or turning the volume up while it plays all say «I like this», as a SOFT like.
 *
 * Each one is kept in a small local log that [AffinityEngine.buildProfile] folds into the same per-artist taste a play or a like
 * feeds (Home, «Para ti», the queue), at a fraction of a like ([AffinityEngine.SOFT_LIKE_WEIGHT]). The same song counts once a
 * day whatever the action ([appended]). A song or artist marked «No me gusta», «No recomendar» or «Menos de esto» gets nothing
 * from it (the engine drops it). The file lives in the profile's own folder ([iad1tya.echo.music.utils.GuestProfile.dir]), like
 * [QuickSkipLog]: a guest never writes the owner's. Bounded at [CAP] entries, written off the main thread once per action.
 * Ids and artist names stay in that file: the shared log only gets the source.
 */
object SoftLikeLog {
    const val CAP = 500
    const val FILE_NAME = "soft_like_log.tsv"

    /** A replay by seeking back counts only after this much of the song was heard ([isUserReplay]). */
    const val REPLAY_MIN_HEARD_MS = 30_000L

    /** …and only when the seek lands at the start: «Anterior» and a tap on the same song go to 0. */
    const val REPLAY_RESTART_AT_MOST_MS = 1_000L

    /** A volume step right after the output changed (headphones, Bluetooth) is the new device's own level, not the user's. */
    const val VOLUME_AFTER_OUTPUT_CHANGE_MS = 3_000L

    /**
     * Row 1901 (registro31: 14 «volume» soft likes in minutes, each a second or two into a song he then skipped): a raise in a song's
     * first seconds sets the level for the new song, it says nothing of liking it. Counts only once this much of it played: the
     * same 30 s the queue reads as «heard» ([SongChainMemory.MIN_HEARD_MS]).
     */
    const val VOLUME_MIN_HEARD_MS = REPLAY_MIN_HEARD_MS

    enum class Source(val key: String) {
        PLAYLIST("playlist"),
        DOWNLOAD("download"),
        SHARE("share"),
        LYRICS("lyrics"),
        REPLAY("replay"),
        VOLUME("volume"),
        ;

        companion object {
            fun of(key: String): Source? = entries.firstOrNull { it.key == key }
        }
    }

    data class Entry(
        val songId: String,
        val artistId: String?,
        val artistName: String?,
        val atMs: Long,
        val source: Source,
    )

    /** Pure: the local day of [atMs], the unit «the same song counts once a day» is measured in. */
    fun dayOf(atMs: Long, zone: ZoneId): Long = Instant.ofEpochMilli(atMs).atZone(zone).toLocalDate().toEpochDay()

    /** Pure: [entries] plus [entry] unless the same song already has one that day; the oldest dropped beyond [cap]. */
    fun appended(entries: List<Entry>, entry: Entry, zone: ZoneId, cap: Int = CAP): List<Entry> {
        val day = dayOf(entry.atMs, zone)
        if (entries.any { it.songId == entry.songId && dayOf(it.atMs, zone) == day }) return entries
        return (entries + entry).takeLast(cap)
    }

    /** Everything [isUserReplay] / [isUserVolumeRaise] need about the player, read by the service when the event happens. */
    data class PlayerFacts(
        val appMovedOn: Boolean,
        val historyPaused: Boolean,
        val listenTogetherGuest: Boolean,
        val castingOrMirror: Boolean,
    ) {
        val learns: Boolean get() = !appMovedOn && !historyPaused && !listenTogetherGuest && !castingOrMirror
    }

    /**
     * Pure: the user played the song again — repeat-one finished a loop ([repeatLoop]), or a seek inside the same song went back
     * to its start ([sameSong], at most [REPLAY_RESTART_AT_MOST_MS]) after at least [REPLAY_MIN_HEARD_MS] of it.
     */
    fun isUserReplay(repeatLoop: Boolean, sameSong: Boolean, fromMs: Long, toMs: Long, facts: PlayerFacts): Boolean {
        if (!facts.learns) return false
        if (repeatLoop) return true
        return sameSong && fromMs >= REPLAY_MIN_HEARD_MS && toMs in 0..REPLAY_RESTART_AT_MOST_MS
    }

    /**
     * Pure: the media volume went UP while a song plays, at least [VOLUME_MIN_HEARD_MS] into it ([positionMs]), not straight after an
     * output change, and this song did not count it yet ([alreadyCounted]). An unknown previous level ([previous] < 0) never counts.
     */
    fun isUserVolumeRaise(
        previous: Int,
        volume: Int,
        muted: Boolean,
        playing: Boolean,
        msSinceOutputChange: Long,
        alreadyCounted: Boolean,
        facts: PlayerFacts,
        positionMs: Long,
    ): Boolean =
        // Fresh review: from 0 is the stream un-muted (Android reads 0 while muted), not the user raising the level.
        previous > 0 && volume > previous && !muted && playing && !alreadyCounted &&
            positionMs >= VOLUME_MIN_HEARD_MS &&
            msSinceOutputChange >= VOLUME_AFTER_OUTPUT_CHANGE_MS && facts.learns

    fun encode(e: Entry): String =
        listOf(e.songId.clean(), e.artistId.orEmpty().clean(), e.artistName.orEmpty().clean(), e.atMs, e.source.key)
            .joinToString("\t")

    fun decode(line: String): Entry? {
        val p = line.split('\t')
        if (p.size != 5 || p[0].isBlank()) return null
        return Entry(
            songId = p[0],
            artistId = p[1].ifBlank { null },
            artistName = p[2].ifBlank { null },
            atMs = p[3].toLongOrNull() ?: return null,
            source = Source.of(p[4]) ?: return null,
        )
    }

    private val lock = Any()

    fun read(file: File): List<Entry> = synchronized(lock) { readUnlocked(file) }

    /** Adds [entry] (once a day per song) through a temporary file, so a crash mid-write never leaves half a log. */
    fun append(file: File, entry: Entry, zone: ZoneId = ZoneId.systemDefault(), cap: Int = CAP): Boolean {
        synchronized(lock) {
            val before = readUnlocked(file)
            val after = appended(before, entry, zone, cap)
            if (after === before) return false
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(after.joinToString("\n", transform = ::encode))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
            return true
        }
    }

    /** «Borrar historial de escucha» forgets these too, like [QuickSkipLog.clear]. */
    fun clear(file: File) {
        synchronized(lock) {
            file.delete()
            File(file.parentFile, file.name + ".tmp").delete()
        }
    }

    fun read(context: Context): List<Entry> = read(file(context))

    fun clear(context: Context) = clear(file(context))

    /**
     * Records a soft like of [songId] off the main thread. [artistId] / [artistName] are the song's primary artist when the
     * caller has them; without an id the stored song's first artist is used, and a song with no known artist id is not recorded.
     */
    fun record(context: Context, songId: String?, source: Source, artistId: String? = null, artistName: String? = null) {
        if (songId.isNullOrBlank()) return
        val app = context.applicationContext
        app.applicationScope.launch(Dispatchers.IO) {
            runCatching {
                // Fresh review: «Pausar historial de escucha» stops every kind of soft like, the UI's ones too.
                if (app.dataStore.data.first()[iad1tya.echo.music.constants.PauseListenHistoryKey] == true) return@runCatching
                var id = artistId?.takeIf { it.isNotBlank() }
                var name = artistName?.takeIf { it.isNotBlank() }
                if (id == null) {
                    val stored = iad1tya.echo.music.db.MusicDatabaseEntryPoint.get(app).getSongById(songId)?.artists?.firstOrNull()
                    id = stored?.id?.takeIf { it.isNotBlank() }
                    if (name == null) name = stored?.name?.takeIf { it.isNotBlank() }
                }
                // The engine checks «No recomendar» by artist id: a soft like without one would count for nothing.
                if (id == null) return@runCatching
                val added = append(file(app), Entry(songId, id, name, System.currentTimeMillis(), source))
                Timber.tag("TASTE").i("TASTE soft like source=%s counted=%b", source.key, added)
                if (source in STRONG) strong.tryEmit(songId)
            }
        }
    }

    /** Row 1906: the soft likes that teach the model as two songs heard when they are of the song playing now (owner's list). */
    val STRONG = setOf(Source.PLAYLIST, Source.DOWNLOAD, Source.REPLAY)

    /** Row 1906: the song of each [STRONG] soft like, for the service ([iad1tya.echo.music.playback.learnStrongSign]). */
    val strong = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** Pure: the one song of an action that adds or downloads exactly one; a whole album or list at once is a bulk copy (null). */
    fun singleSong(songIds: List<String>): String? = songIds.filter { it.isNotBlank() }.distinct().singleOrNull()

    /** [record] for an action on [songIds], only when it is one song ([singleSong]). */
    fun recordSingle(context: Context, songIds: List<String>, source: Source) {
        singleSong(songIds)?.let { record(context, it, source) }
    }

    private fun file(context: Context) = File(iad1tya.echo.music.utils.GuestProfile.dir(context.applicationContext.filesDir), FILE_NAME)

    private fun readUnlocked(file: File): List<Entry> =
        if (!file.isFile) emptyList() else file.readLines().mapNotNull(::decode).takeLast(CAP)

    private fun String.clean() = replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
}
