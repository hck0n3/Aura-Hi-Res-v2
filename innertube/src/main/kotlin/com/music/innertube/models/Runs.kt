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

fun List<List<Run>>.clean(): List<List<Run>> =
    if (getOrNull(0)?.getOrNull(0)?.navigationEndpoint != null ||
        (getOrNull(0)?.getOrNull(0)?.text?.contains(regex = Regex("[&,]"))) != false
    ) {
        this
    } else {
        this.drop(1)
    }

fun List<Run>.oddElements() =
    filterIndexed { index, _ ->
        index % 2 == 0
    }
