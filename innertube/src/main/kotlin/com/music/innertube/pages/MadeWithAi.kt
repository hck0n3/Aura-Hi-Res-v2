package com.music.innertube.pages

internal const val HOW_THIS_WAS_MADE_FIELDS =
    "engagementPanels.engagementPanelSectionListRenderer.content.structuredDescriptionContentRenderer.items.howThisWasMadeSectionViewModel"

/** The help article YouTube links from «altered or synthetic content»; the note's text itself comes in the user's language. */
private const val SYNTHETIC_CONTENT_ARTICLE = "answer/15447836"

/** Whether the masked answer carries YouTube's AI note; null when it has no description to read. Pure. */
fun readMadeWithAi(json: String): Boolean? = when {
    "structuredDescriptionContentRenderer" !in json -> null
    else -> "howThisWasMadeSectionViewModel" in json && SYNTHETIC_CONTENT_ARTICLE in json
}
