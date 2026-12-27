package com.music.innertube.models

import kotlinx.serialization.Serializable

@Serializable
data class Thumbnails(
    // Row 2307: a result without a cover comes as `{}`, and one of them made the whole search unreadable.
    val thumbnails: List<Thumbnail> = emptyList(),
)

@Serializable
data class Thumbnail(
    val url: String,
    val width: Int?,
    val height: Int?,
)
