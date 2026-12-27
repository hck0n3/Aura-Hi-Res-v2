package iad1tya.echo.music.localmedia

import java.text.Normalizer
import java.util.Locale
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One of the person's own songs, with what the rules of a list and the search for copies ask about it. Times are epoch ms. */
data class OwnTrack(
    val id: String,
    val title: String,
    val artists: List<Named>,
    val seconds: Int,
    val year: Int?,
    val mime: String?,
    val bytes: Long,
    val genres: List<Named> = emptyList(),
    val addedAt: Long = 0,
    val liked: Boolean = false,
    val plays: Int = 0,
    val lastPlayedAt: Long = 0,
) {
    /** Kilobits of the file per second of music; 0 when either is unknown. */
    val kbps: Int get() = if (seconds > 0 && bytes > 0) (bytes * 8 / 1000 / seconds).toInt() else 0
    val format: String get() = ownFormatOf(mime)
    val lossless: Boolean get() = format in LosslessFormats

    /** More than a CD can hold (1411 kbps), which the phone's library says even when it doesn't say the bits. */
    val hiRes: Boolean get() = format == "DSD" || (lossless && kbps > CdKbps)

    /** "FLAC", "Hi-Res FLAC", "MP3 320". */
    val quality: String get() = when {
        hiRes && format != "DSD" -> "Hi-Res $format"
        lossless || kbps == 0 -> format
        else -> "$format ${usualKbps(kbps)}"
    }

    data class Named(val id: String, val name: String)
}

private const val CdKbps = 1420
private val LosslessFormats = setOf("FLAC", "ALAC", "WAV", "AIFF", "APE", "WV", "TTA", "DSD")
private val UsualKbps = listOf(64, 96, 128, 160, 192, 224, 256, 320)

/** The cover inside a file adds to its size: 324 is a 320. */
private fun usualKbps(kbps: Int): Int = UsualKbps.firstOrNull { kbps in (it - it / 25)..(it + it / 12) } ?: kbps

fun ownFormatOf(mime: String?): String {
    val kind = mime.orEmpty().lowercase(Locale.ROOT).substringAfter('/').substringBefore(';').removePrefix("x-")
    return when (kind) {
        "mpeg", "mp3", "mpeg3" -> "MP3"
        "mp4", "m4a", "mp4a-latm", "aac", "aac-adts", "3gpp" -> "AAC"
        "flac" -> "FLAC"
        "alac" -> "ALAC"
        "wav", "wave", "vnd.wave" -> "WAV"
        "aiff", "aif" -> "AIFF"
        "ape", "monkeys-audio" -> "APE"
        "wavpack" -> "WV"
        "dsd", "dsf", "dff" -> "DSD"
        "ogg", "vorbis" -> "OGG"
        "opus" -> "OPUS"
        "ms-wma" -> "WMA"
        else -> kind.uppercase(Locale.ROOT).ifEmpty { "?" }
    }
}

/** Without accents, capitals or signs: what two spellings of the same name have in common. */
internal fun foldName(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFKD)
        .replace(Regex("""\p{Mn}+"""), "")
        .lowercase(Locale.ROOT)
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()

private val Bracketed = Regex("""[(\[]([^)\]]*)[)\]]""")
private val OfficialTag = Regex(
    "^(?:official (?:music )?video(?: clip)?|official (?:hd|4k) video|official audio|audio oficial|video ?clip oficial|video oficial|clip officiel)(?: (?:hd|4k))?$",
)

/** "Marc Anthony - Vivir Mi Vida (Official Video)" is "Vivir Mi Vida"; a remix or a live take is another song. */
private fun titleKey(title: String, artist: String): String {
    val head = title.substringBefore(" - ", "")
    val own = if (head.isNotEmpty() && foldName(head) == foldName(artist)) title.substringAfter(" - ") else title
    val bare = foldName(own.replace(Bracketed) { if (OfficialTag.matches(foldName(it.groupValues[1]))) " " else it.value })
    // A title of signs alone is still a title.
    return bare.ifEmpty { own.trim().lowercase(Locale.ROOT) }
}

/** Seconds between two copies of a song: encoders and trimmed silence. */
private const val CopySlackSeconds = 3

/**
 * Row 2323: the same song more than once, the best copy first (lossless, then more music per second, then the bigger
 * file). Same title and first artist, and as long; a song of unknown length is not compared.
 */
fun songsTwice(songs: List<OwnTrack>): List<List<OwnTrack>> {
    val best = compareByDescending<OwnTrack> { it.lossless }.thenByDescending { it.kbps }.thenByDescending { it.bytes }.thenBy { it.id }
    return songs.filter { it.seconds > 0 && it.artists.isNotEmpty() }
        .groupBy { titleKey(it.title, it.artists.first().name) to foldName(it.artists.first().name) }
        .values.filter { it.size > 1 }
        .flatMap { same ->
            val groups = ArrayList<MutableList<OwnTrack>>()
            same.sortedBy { it.seconds }.forEach { song ->
                val open = groups.lastOrNull()
                if (open != null && song.seconds - open.first().seconds <= CopySlackSeconds) open += song else groups += mutableListOf(song)
            }
            groups.filter { it.size > 1 }.map { it.sortedWith(best) }
        }
        .sortedBy { foldName(it.first().title) }
}

/**
 * Row 2324: one rule of a list that fills itself, with the words Aura PC keeps them in. Two of the same kind are either
 * of them (salsa or merengue); different ones, all of them. What was done with a song always counts whole.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("by")
sealed interface AutoRule {
    @Serializable @SerialName("genre")
    data class Genre(val id: String, val name: String = "") : AutoRule

    @Serializable @SerialName("artist")
    data class Artist(val id: String, val name: String = "") : AutoRule

    /** "hires", "lossless", or a format as the songs say it: "FLAC". */
    @Serializable @SerialName("sound")
    data class Sound(@SerialName("is") val sound: String) : AutoRule

    @Serializable @SerialName("years")
    data class Years(val from: Int, val to: Int) : AutoRule

    @Serializable @SerialName("added")
    data class Added(val days: Int) : AutoRule

    @Serializable @SerialName("done")
    data class Done(val what: AutoDone) : AutoRule
}

@Serializable
enum class AutoDone {
    @SerialName("liked") LIKED,
    @SerialName("often") OFTEN,
    @SerialName("never") NEVER,
    @SerialName("lately") LATELY,
    @SerialName("forgotten") FORGOTTEN;

    internal fun fits(song: OwnTrack, now: Long): Boolean = when (this) {
        LIKED -> song.liked
        OFTEN -> song.plays >= OftenPlays
        NEVER -> song.plays == 0
        LATELY -> song.plays > 0 && song.lastPlayedAt >= now - LatelyDays * DayMs
        FORGOTTEN -> song.plays > 0 && song.lastPlayedAt < now - ForgottenDays * DayMs
    }
}

private const val DayMs = 86_400_000L
private const val OftenPlays = 5
private const val LatelyDays = 30
private const val ForgottenDays = 180

/** The kinds in the order the sentence says them. */
enum class AutoKind(val start: Boolean) {
    GENRE(true), ARTIST(false), SOUND(true), DONE(true), YEARS(true), ADDED(false)
}

val AutoRule.kind: AutoKind
    get() = when (this) {
        is AutoRule.Genre -> AutoKind.GENRE
        is AutoRule.Artist -> AutoKind.ARTIST
        is AutoRule.Sound -> AutoKind.SOUND
        is AutoRule.Done -> AutoKind.DONE
        is AutoRule.Years -> AutoKind.YEARS
        is AutoRule.Added -> AutoKind.ADDED
    }

private fun AutoRule.fits(song: OwnTrack, now: Long): Boolean = when (this) {
    is AutoRule.Genre -> song.genres.any { it.id == id }
    is AutoRule.Artist -> song.artists.any { it.id == id || (name.isNotEmpty() && foldName(it.name) == foldName(name)) }
    is AutoRule.Sound -> when (sound) {
        "hires" -> song.hiRes
        "lossless" -> song.lossless
        else -> song.format.equals(sound, ignoreCase = true)
    }
    is AutoRule.Years -> song.year != null && song.year in minOf(from, to)..maxOf(from, to)
    is AutoRule.Added -> song.addedAt >= now - days * DayMs
    is AutoRule.Done -> what.fits(song, now)
}

/** What the rules let through, in the order given. */
fun songsRuledBy(songs: List<OwnTrack>, rules: List<AutoRule>, now: Long): List<OwnTrack> {
    val (done, rest) = rules.partition { it is AutoRule.Done }
    val kinds = rest.groupBy { it.kind }.values
    return songs.filter { song -> done.all { it.fits(song, now) } && kinds.all { same -> same.any { it.fits(song, now) } } }
}

/** What is kept of a list: its name and its rules, never its songs. */
@Serializable
data class AutoList(val id: String, val source: String, val title: String, val rules: List<AutoRule>)

/** All of them in one setting, newest first. A list this version can't read (a rule of a later one) stays as it is. */
object AutoLists {
    private val json = Json { ignoreUnknownKeys = true }

    private fun kept(stored: String?): List<JsonElement> =
        runCatching { json.parseToJsonElement(stored.orEmpty()) as JsonArray }.getOrDefault(JsonArray(emptyList()))

    fun read(stored: String?): List<AutoList> =
        kept(stored).mapNotNull { runCatching { json.decodeFromJsonElement(AutoList.serializer(), it) }.getOrNull() }

    fun with(stored: String?, list: AutoList): String {
        val new = json.encodeToJsonElement(AutoList.serializer(), list)
        val lists = kept(stored)
        val at = lists.indexOfFirst { it.listId() == list.id }
        return JsonArray(if (at < 0) listOf(new) + lists else lists.toMutableList().also { it[at] = new }).toString()
    }

    fun without(stored: String?, id: String): String = JsonArray(kept(stored).filter { it.listId() != id }).toString()

    private fun JsonElement.listId(): String? = runCatching { jsonObject["id"]?.jsonPrimitive?.content }.getOrNull()
}

/** How many times a song was heard and the last one, in the history's own clock (`ListeningStats.storedMillis`). */
data class OwnSongPlays(val id: String, val plays: Int, val lastAt: Long)
