package iad1tya.echo.music.reco

import iad1tya.echo.music.stats.StatsPlayRow
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Row 1679 (owner 2026-12-18, «Mixes del día con nombre: por ejemplo «Viernes por la noche: dembow» o «Domingo por la mañana: alabanza
 * tranquila», que cambian según el día y la hora»): Inicio's time-of-day mix learns per day of the week and part of the day (7 × 4
 * slots) from the local `event` table, and is named after the slot and what the user plays in it.
 *
 * With fewer than [TimeOfDayTaste.MIN_SONGS] songs played in the slot, the mix is exactly the one of row 1622 (by the hour's part of
 * the day, its old title). The name says only what the stored data says:
 *  - the style: the one most of the slot's songs have ([dominantStyle]), by the same per-song style the smart queue reads;
 *  - «alabanza» only when most of the slot's songs are by artists the faith data calls Christian ([ArtistFaith]), never by a word;
 *  - «en calma» only when most of them were measured slow by the DJ transition's tempo reading ([isSlow]); otherwise no adjective.
 * Pure (no Android, no database): HomeViewModel does the reads.
 */
object DayMixName {
    /** The part of the day: the mix's own buckets (5-11 h, 12-18 h, the rest), with the night split at midnight. */
    enum class Part { MORNING, AFTERNOON, NIGHT, LATE_NIGHT }

    fun partOf(hour: Int): Part = when (hour) {
        in 0..4 -> Part.LATE_NIGHT
        in 5..11 -> Part.MORNING
        in 12..18 -> Part.AFTERNOON
        else -> Part.NIGHT
    }

    /** The day of a stored `event.timestamp` (local wall-clock time read as UTC, as `ListeningStats.fromStored` reads it). */
    fun dayOfStored(ms: Long): DayOfWeek = LocalDate.ofEpochDay(Math.floorDiv(ms, 86_400_000L)).dayOfWeek

    /** The songs played most in the slot ([day], [part]), most first (a tie: the latest played first), at most [TimeOfDayTaste.CANDIDATES]. */
    fun slotIds(plays: List<StatsPlayRow>, day: DayOfWeek, part: Part): List<String> {
        val count = HashMap<String, Int>()
        val latest = HashMap<String, Long>()
        for (play in plays) {
            if (partOf(TimeOfDayTaste.hourOfStored(play.timestamp)) != part || dayOfStored(play.timestamp) != day) continue
            count[play.songId] = (count[play.songId] ?: 0) + 1
            if (play.timestamp > (latest[play.songId] ?: Long.MIN_VALUE)) latest[play.songId] = play.timestamp
        }
        return count.keys
            .sortedWith(compareByDescending<String> { count.getValue(it) }.thenByDescending { latest.getValue(it) })
            .take(TimeOfDayTaste.CANDIDATES)
    }

    /** What is known of one of the slot's songs: its style id (null unknown), its artist's faith (null unknown), measured slow. */
    data class SongFacts(val style: String?, val christian: Boolean?, val slow: Boolean)

    /** The slot's name: [style] (a [MusicStyle] id) or [praise] («alabanza»), [calm] only with one of them. */
    data class Label(val day: DayOfWeek, val part: Part, val style: String?, val praise: Boolean, val calm: Boolean)

    /** The style more than half of [facts] have; null when none does. */
    fun dominantStyle(facts: List<SongFacts>): String? {
        if (facts.isEmpty()) return null
        val (style, n) = facts.mapNotNull { it.style }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.toPair() ?: return null
        return style.takeIf { n * 2 > facts.size }
    }

    fun label(day: DayOfWeek, part: Part, facts: List<SongFacts>): Label {
        val style = dominantStyle(facts)
        val christian = facts.isNotEmpty() && facts.count { it.christian == true } * 2 > facts.size
        // «alabanza» stands for the plain worship style or no style at all, and only when the faith data says so.
        val praise = christian && (style == null || style == MusicStyle.WORSHIP)
        val word = if (style == MusicStyle.WORSHIP) null else style
        val calm = (praise || word != null) && facts.count { it.slow } * 2 > facts.size
        return Label(day, part, word, praise, calm)
    }

    /** Row 1679 (fresh review): a mix leaned on its slot, and what is known of each song it holds ([SongFacts] by song id). */
    data class Slot(val day: DayOfWeek, val part: Part, val facts: Map<String, SongFacts>)

    /** What a shelf shows of the mix ([songs]) and its name ([label], null = the old title). */
    data class Named<T>(val label: Label?, val songs: List<T>)

    /**
     * Row 1679 (fresh review): the name is read from the songs the shelf really shows ([songs], after Inicio's «already shown» rule),
     * not from the slot's own: the mix also holds songs of the pool. «alabanza» keeps only the Christian ones (the faith data's
     * call, as the name); when that would leave fewer than [TimeOfDayTaste.MIN_SONGS], all stay and the name has no word.
     */
    fun <T> named(slot: Slot?, songs: List<T>, id: (T) -> String): Named<T> {
        if (slot == null || songs.isEmpty()) return Named(null, songs)
        val unknown = SongFacts(style = null, christian = null, slow = false)
        val shown = label(slot.day, slot.part, songs.map { slot.facts[id(it)] ?: unknown })
        if (!shown.praise) return Named(shown, songs)
        val christian = songs.filter { slot.facts[id(it)]?.christian == true }
        if (christian.size < TimeOfDayTaste.MIN_SONGS) return Named(Label(slot.day, slot.part, null, praise = false, calm = false), songs)
        return Named(label(slot.day, slot.part, christian.map { slot.facts.getValue(id(it)) }), christian)
    }

    /**
     * Measured slow by the DJ transition ([iad1tya.echo.music.playback.DjTrackFactsStore]): every reading a tempo (> 0), the two
     * readings agreeing as the DJ requires, and all below the range it calls energetic. Unmeasured (-1) or no steady beat (0): not slow.
     */
    fun isSlow(bpmA: Double, bpmZ: Double): Boolean {
        val bpms = listOf(bpmA, bpmZ).filter { it > 0.0 }
        if (bpms.isEmpty()) return false
        val agree = iad1tya.echo.music.playback.DjGenreTable.TEMPO_AGREE
        if (bpms.size == 2 && kotlin.math.abs(bpms[0] - bpms[1]) > agree * bpms.max()) return false
        return bpms.all { it < iad1tya.echo.music.playback.DjGenreTable.ENERGETIC_BPM.start }
    }
}
