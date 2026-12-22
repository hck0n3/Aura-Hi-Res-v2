package com.music.innertube.models

import kotlinx.serialization.Serializable

@Serializable
data class Runs(
    val runs: List<Run>?,
)

@Serializable
data class Run(
    val text: String,
    val navigationEndpoint: NavigationEndpoint?,
)

private const val compactCountSuffixPattern =
    "KkMmBbTt\\u4e07\\u842c\\u5104\\u4ebf\\u5146\\u5343\\ucc9c\\ub9cc\\uc5b5"
private val countTextRegex =
    Regex("""\p{Nd}[\p{Nd}\s,.\uFF0C\uFF0E]*[$compactCountSuffixPattern]*""")
private val separatedSuffixRegex = Regex("""\s+(?=[$compactCountSuffixPattern]$)""")

fun Runs?.extractCountText(): String? {
    val texts = this?.runs
        ?.map { it.text.trim() }
        ?.filter { it.isNotEmpty() }
        .orEmpty()

    return texts
        .joinToString(separator = "")
        .extractCountValue()
        ?: texts.firstNotNullOfOrNull { it.extractCountValue() }
}

private fun String.extractCountValue(): String? =
    countTextRegex.find(this)
        ?.value
        ?.trim()
        ?.replace(separatedSuffixRegex, "")
        ?.takeIf { value -> value.any { it.isDigit() } }

fun List<Run>.splitBySeparator(): List<List<Run>> {
    val res = mutableListOf<List<Run>>()
    var tmp = mutableListOf<Run>()
    forEach { run ->
        if (run.text == " • ") {
            res.add(tmp)
            tmp = mutableListOf()
        } else {
            tmp.add(run)
        }
    }
    res.add(tmp)
    return res
}

/**
 * The view count of a song / video subtitle («Coldplay • 1382 M de visualizaciones»), as YouTube wrote it: the first part after
 * the first bullet that is one plain run (no link, so no artist nor album) holding a digit and a letter (a year «2024» or a
 * duration «4:26» is not one). Null when there is none.
 */
fun List<Run>.viewCountText(): String? =
    splitBySeparator().drop(1).firstNotNullOfOrNull { part ->
        part.singleOrNull()
            ?.takeIf { it.navigationEndpoint == null }
            ?.text
            ?.trim()
            ?.takeIf { text -> text.any { it.isDigit() } && text.any { it.isLetter() } }
    }

/**
 * The audience of an artist card's subtitle («1,2 M de suscriptores»), as YouTube wrote it: the first part that is one plain run
 * (no link) holding a digit and a letter, the first part included (a bare «Artista» has no digit). Null when there is none.
 */
fun List<Run>.audienceText(): String? =
    splitBySeparator().firstNotNullOfOrNull { part ->
        part.singleOrNull()
            ?.takeIf { it.navigationEndpoint == null }
            ?.text
            ?.trim()
            ?.takeIf { text -> text.any { it.isDigit() } && text.any { it.isLetter() } }
    }

private val durationRegex = Regex("""\p{Nd}{1,3}(:\p{Nd}{2}){1,2}""")

/** Aura row 2005: [text] is a track length («3:45», «1:01:03»), which YouTube never means as an artist when the run has no link. */
fun isDurationText(text: String): Boolean = durationRegex.matches(text.trim())

/** «1,3 M de visualizaciones», «779 reproducciones»: a number whose last word is not a name («50 Cent», «3 Doors Down»). */
private fun isCountText(text: String): Boolean {
    val words = text.trim().split(Regex("[\\s\\u00a0]+"))
    return words.size > 1 && words.first().first().isDigit() && words.last().first().isLowerCase()
}

private val yearRegex = Regex("\\p{Nd}{4}")

/** Aura row 2005: the artists of an album's subtitle («Álbum • David Meece • 1978»): as [artistCredit], without its closing year. */
fun List<List<Run>>.albumArtistCredit(): List<Run> {
    val closesWithYear = size > 1 && last().singleOrNull()?.text?.trim()?.let(yearRegex::matches) == true
    return (if (closesWithYear) dropLast(1) else this).artistCredit(labelled = true)
}

private val Run.isArtistLink: Boolean
    get() = navigationEndpoint?.browseEndpoint?.let { endpoint ->
        val pageType = endpoint.browseEndpointContextSupportedConfigs?.browseEndpointContextMusicConfig?.pageType
        endpoint.browseId.startsWith("UC") || pageType?.endsWith("ARTIST") == true || pageType?.endsWith("USER_CHANNEL") == true
    } == true

private val Run.isAlbumLink: Boolean
    get() = navigationEndpoint?.browseEndpoint?.let { it.isAlbumEndpoint || it.browseId.startsWith("MPRE") } == true

/**
 * Aura row 2005 (owner 2026-12-22: «no aparece el artista, solo la duración»): the artists of a song's subtitle, found by what they
 * are and not by their place — the first part with an artist or channel link. YouTube Music writes the same line with or without its
 * type («Canción • David Meece • 3:45», «David Meece • 3:45»), and the fixed place then read the length as the artist. Without any
 * link: the part after the type label when [labelled] (the first one when it is the only one left), never a length, a count nor an album.
 */
fun List<List<Run>>.artistCredit(labelled: Boolean): List<Run> {
    val credit = firstOrNull { part -> part.any { it.isArtistLink } } ?: run {
        val plain = filter { part ->
            val text = part.joinToString("") { it.text }
            part.isNotEmpty() && part.none { it.isAlbumLink } && !isDurationText(text) && !isCountText(text)
        }
        (if (labelled) plain.getOrNull(1) else null) ?: plain.firstOrNull()
    }
    return credit.orEmpty().oddElements()
}

/** Aura row 2005: the album of a song's subtitle, wherever it is in the line. */
fun List<List<Run>>.albumLink(): Run? = firstNotNullOfOrNull { part -> part.firstOrNull { it.isAlbumLink } }

fun List<Run>.oddElements() =
    filterIndexed { index, _ ->
        index % 2 == 0
    }
