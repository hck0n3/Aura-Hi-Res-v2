package iad1tya.echo.music.playback

import iad1tya.echo.music.playlistimport.MusicRequestFocusFilter

/**
 * Registry row 1207 (owner 2026-12-14: «filtros interactivos en tiempo real (variar entre canciones conocidas o
 * descubrimientos)»): the «Conocidas · Equilibrado · Descubrir» choice of the smart queue, in the queue's autoplay footer.
 *
 *  · [BALANCED] is exactly what the smart queue did before: [term] is 0 for every song.
 *  · [FAMILIAR] / [DISCOVER] only change the ORDER: a song of an artist the taste profile does not know (Conocidas), or of
 *    one it knows (Descubrir), goes [BIAS] places later. Nothing is filtered: the style gate (rows 354/999), the no-repeat
 *    rule (rows 650/1015) and every other filter stay the same, so Conocidas is «known artists, songs never heard».
 *
 * «Known» is the rule «Pedir música» uses for Conocido (row 411): the artist has positive weight in the taste profile
 * (`TasteProfile.isKnownArtist`), trying its «- Topic» / «VEVO» forms too. Pure, no Android types.
 */
internal enum class SmartQueueFocus {
    FAMILIAR,
    BALANCED,
    DISCOVER,
    ;

    companion object {
        /** About six places, the same scale as «Menos de esto» (row 721). A chosen value, not measured. */
        const val BIAS = TailRerank.SOFT_DEMOTION

        /** The stored choice; anything unknown or missing is [BALANCED] (the behaviour before the control existed). */
        fun of(name: String?): SmartQueueFocus = values().firstOrNull { it.name == name } ?: BALANCED

        /** What [focus] adds to a song's `orderedByTaste` key (lower = earlier). */
        fun term(focus: SmartQueueFocus, known: Boolean): Double = when (focus) {
            BALANCED -> 0.0
            FAMILIAR -> if (known) 0.0 else BIAS
            DISCOVER -> if (known) BIAS else 0.0
        }

        /** Any of [artistNames] is an artist the user already listens to (row 411's «Conocido»). */
        fun isKnown(artistNames: List<String>, isKnownArtist: (String) -> Boolean): Boolean =
            artistNames.any { name -> MusicRequestFocusFilter.artistVariants(name).any(isKnownArtist) }
    }
}
