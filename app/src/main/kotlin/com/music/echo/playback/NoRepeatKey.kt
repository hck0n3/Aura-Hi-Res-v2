package iad1tya.echo.music.playback

import java.text.Normalizer

/**
 * "Is this the same SONG?" for the infinite / smart queue — the identity the no-repeat rule compares.
 *
 * A song reaches the queue under many mediaIds: the album track, the "Official Video", the lyric video,
 * the remaster, the single, a "feat." re-credit. Matching on mediaId alone let all of them through as
 * "new", and the older title key (`AiPlaylistGenerator.dedupKey`, kept as is for "Pedir música") only
 * stripped bracketed text, so "Song - Remastered 2011", "Song (feat. X)" with a different bracket style,
 * "Café" vs "Cafe" or "Artist - Topic" vs "Artist" still counted as different songs.
 *
 * What is deliberately KEPT as a difference: `live`, `acoustic`, `remix`, `instrumental`, `karaoke`,
 * `cover`, `sped up`, `slowed` — those are other recordings a listener may well want, and merging them
 * would hide real songs. What is dropped: pure packaging (remaster, version/edit labels, video/audio/lyrics
 * labels, quality tags, mono/stereo, deluxe/bonus, explicit/clean) and featured-artist credits.
 *
 * Pure function, no Android types: unit-testable on the JVM.
 */
object NoRepeatKey {

    private val bracketed = Regex("""[(\[{][^)\]}]*[)\]}]""")
    private val combiningMarks = Regex("""\p{M}+""")
    private val nonWord = Regex("""[^\p{L}\p{N}\s]""")
    private val spaces = Regex("""\s+""")

    // "feat. X", "ft X", "featuring X", "con X" is NOT touched (it is also an ordinary word in Spanish titles).
    private val featuredTail = Regex("""\b(feat|ft|featuring)\b.*$""")

    // " - Remastered 2011", " - Single Version", " - Radio Edit", " - Official Video" ... : a dash-separated
    // tail made ONLY of packaging words (plus years) is dropped; a tail with any other word is kept.
    private val packagingWords = setOf(
        "remaster", "remastered", "remasterizado", "remasterizada", "version", "versión", "versao", "single",
        "album", "álbum", "radio", "edit", "original", "mix", "mono", "stereo", "estéreo", "deluxe", "bonus",
        "track", "official", "oficial", "video", "vídeo", "audio", "lyric", "lyrics", "letra", "visualizer",
        "visualiser", "hd", "hq", "4k", "explicit", "clean", "music", "the", "de", "la", "extended", "full",
        "song", "canción", "cancion", "with", "new", "edition", "anniversary", "aniversario",
    )
    private val yearOrDigits = Regex("""^\d{2,4}$""")

    private val dashTail = Regex("""\s[-–—|]\s(.+)$""")

    private val topicSuffix = Regex("""\s*-\s*topic$""")
    private val vevoSuffix = Regex("""vevo$""")

    /**
     * Owner 2026-12-17 («Que la cola pueda repetir lo oído hace más de 90 días»): how far back the smart queue's play-history
     * memory reaches. A song heard within this window never comes back; one last heard before it may.
     */
    const val HISTORY_WINDOW_DAYS = 90L

    /**
     * The oldest `event.timestamp` that still counts as heard at [now]. The column stores the device's local date-time read as
     * UTC (db.Converters), so the cut is computed the same way.
     */
    fun historySince(now: java.time.LocalDateTime): Long =
        now.minusDays(HISTORY_WINDOW_DAYS).toInstant(java.time.ZoneOffset.UTC).toEpochMilli()

    /** Row 1662: an `event.timestamp` still inside the window that starts at [since] ([historySince]), as the queries' `timestamp > :since`. */
    fun heardSince(timestamp: java.time.LocalDateTime, since: Long): Boolean =
        timestamp.toInstant(java.time.ZoneOffset.UTC).toEpochMilli() > since

    /** Normalised song identity: `title|primaryArtist`, both folded and stripped of packaging. */
    fun of(title: String, primaryArtist: String?): String =
        "${normalizeTitle(title)}|${normalizeArtist(primaryArtist)}"

    /**
     * The smart queue's identity (owner 2026-12-08): [of], where a live, acoustic or remix version is the same song, the
     * uploader's own «Artist - Song» prefix is dropped, and the artist is the first of a joined byline («A & B», «A, B»)
     * compared without spaces («BadBunnyVEVO» = «Bad Bunny»).
     */
    fun queueOf(title: String, primaryArtist: String?): String = queueKey(title, primaryArtist, keepLiveAndRemix = false)

    /**
     * Row 1220 (owner 2026-12-14, «Solo en Descubrir»): [queueOf] plus a version tag, so a live or remix version is not the
     * same song as its studio original. The tag is ONLY the marker — `live` («Live», «En Vivo», «Ao Vivo») and/or `remix` —
     * never the rest of the bracket or dash tail, so «(Official Live Video)», «(Live Video)», «(En Vivo Oficial)» and «(Live)»
     * are one version, and «(Official Remix)» = «(Remix)». Conservative on purpose (review 2026-12-14): a remixer's name or a
     * venue is dropped too, so every remix of a song is one version and every live one another — when unsure, the same
     * recording, i.e. never a repeat. Acoustic / unplugged stay folded as in [queueOf].
     */
    fun versionOf(title: String, primaryArtist: String?): String = queueKey(title, primaryArtist, keepLiveAndRemix = true)

    /** [versionOf] when it differs from [queueOf] (a live or remix version), else null. */
    fun versionOrNull(title: String, primaryArtist: String?): String? =
        versionOf(title, primaryArtist).takeIf { it != queueOf(title, primaryArtist) }

    private fun queueKey(title: String, primaryArtist: String?, keepLiveAndRemix: Boolean): String {
        val artist = queueArtist(primaryArtist)
        // Row 2193: a title that is still a file's name («01 - Song», «Baby_Nory_-_Song», «Song - Artist») is the same song.
        var t = trackNumber.replace(fold(title).replace('_', ' ').trim(), "")
        val prefix = artistPrefix.find(t)
        if (prefix != null && artist.isNotEmpty()) {
            if (queueArtist(featuredTail.replace(prefix.groupValues[1], " ")) == artist) t = prefix.groupValues[2]
            else if (queueArtist(prefix.groupValues[2]) == artist) t = prefix.groupValues[1]
        }
        val tags = if (keepLiveAndRemix) sortedSetOf<String>() else null
        val singer = normalizeArtist(primaryArtist.orEmpty().split('&', ',').firstOrNull { it.isNotBlank() })
        // «Baby Nory Al Corazon», with nothing between the two.
        val normalized = normalizeTitle(t, foldVersions = true, versionTags = tags).let { n ->
            if (singer.isEmpty()) n else n.removePrefix("$singer ")
        }
        val tagged = if (tags.isNullOrEmpty()) normalized else "$normalized ${tags.joinToString(" ")}"
        return "$tagged|$artist"
    }

    private fun queueArtist(raw: String?): String {
        val first = raw.orEmpty().split('&', ',').firstOrNull { it.isNotBlank() }
        return normalizeArtist(first).replace(" ", "")
    }

    private fun fold(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(combiningMarks, "")

    /** [versionTags], when given (row 1220), collects the `live` / `remix` markers of what [foldVersions] folded away. */
    internal fun normalizeTitle(raw: String, foldVersions: Boolean = false, versionTags: MutableSet<String>? = null): String {
        var t = fold(raw)
        // Brackets first: "(Official Video)", "[Remastered]", "(feat. X)", "(Live)" — see below for live.
        // A bracket that says live/acoustic/remix/... is a DIFFERENT recording: keep its word.
        t = bracketed.replace(t) { m ->
            val inner = m.value.trim('(', ')', '[', ']', '{', '}', ' ')
            if (foldVersions && sameSongVersion.containsMatchIn(inner)) {
                versionTags?.let { tagVersion(inner, it) }
                " "
            } else if (distinguishing.any { inner.contains(it) }) " $inner " else " "
        }
        // Dash tail made only of packaging words.
        val tail = dashTail.find(t)
        if (tail != null) {
            val words = nonWord.replace(tail.groupValues[1], " ").split(spaces).filter { it.isNotBlank() }
            val onlyPackaging = words.isNotEmpty() && words.all { it in packagingWords || yearOrDigits.matches(it) }
            val foldedVersion = foldVersions && sameSongVersion.containsMatchIn(tail.groupValues[1])
            if (onlyPackaging || foldedVersion) {
                if (foldedVersion) versionTags?.let { tagVersion(tail.groupValues[1], it) }
                t = t.substring(0, tail.range.first)
            }
        }
        t = featuredTail.replace(t, " ")
        t = nonWord.replace(t, " ")
        return spaces.replace(t, " ").trim()
    }

    internal fun normalizeArtist(raw: String?): String {
        var a = fold(raw.orEmpty()).trim()
        a = topicSuffix.replace(a, "")
        a = nonWord.replace(a, " ")
        a = spaces.replace(a, " ").trim()
        // "ArtistVEVO" is the same act as "Artist".
        if (a.length > 5 && vevoSuffix.containsMatchIn(a)) a = vevoSuffix.replace(a, "").trim()
        return a
    }

    private val trackNumber = Regex("""^\d{1,3}\s*[-.)]\s+(?=\S)""")
    private val artistPrefix = Regex("""^(.+?)\s[-–—]\s(.+)$""")
    private val sameSongVersion = Regex("""\b(live|en vivo|ao vivo|acoustic|acustic|acustico|acustica|unplugged|remix)\b""")
    private val liveMarker = Regex("""\b(live|en vivo|ao vivo)\b""")
    private val remixMarker = Regex("""\bremix\b""")

    private fun tagVersion(text: String, tags: MutableSet<String>) {
        if (liveMarker.containsMatchIn(text)) tags.add("live")
        if (remixMarker.containsMatchIn(text)) tags.add("remix")
    }

    private val distinguishing = listOf(
        "live", "en vivo", "acoustic", "acustic", "remix", "instrumental", "karaoke", "cover",
        "sped up", "slowed", "nightcore", "reverb", "8d", "unplugged",
    )
}
