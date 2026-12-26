package com.music.innertube.models.response

import com.music.innertube.models.SearchSuggestionsSectionRenderer
import kotlinx.serialization.Serializable

@Serializable
data class GetSearchSuggestionsResponse(
    val contents: List<Content>?,
) {
    @Serializable
    data class Content(
        val searchSuggestionsSectionRenderer: SearchSuggestionsSectionRenderer?,
        /** Row 2287: about one answer in twenty puts the same rows here instead. */
        val sectionListRenderer: SectionList? = null,
    ) {
        val rows: List<SearchSuggestionsSectionRenderer.Content>
            get() = searchSuggestionsSectionRenderer?.contents
                ?: sectionListRenderer?.contents.orEmpty().flatMap { it.musicShelfRenderer?.contents.orEmpty() }
    }

    @Serializable
    data class SectionList(
        val contents: List<Shelf>?,
    ) {
        @Serializable
        data class Shelf(
            val musicShelfRenderer: SearchSuggestionsSectionRenderer?,
        )
    }
}
