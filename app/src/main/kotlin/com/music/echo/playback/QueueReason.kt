package iad1tya.echo.music.playback

/**
 * Registry row 1681 (owner 2026-12-18, «¿Por qué suena esta?»): the main reason the infinite queue put a song in the queue
 * itself, shown as one short line under the song in the queue. Taken only from what decided the song in `orderedByTaste`:
 *
 *  · [Kind.CHAIN_SONG] / [Kind.CHAIN_ARTIST]: the chain he made himself lifted it (row 1676, `SongChainMemory`);
 *  · [Kind.LIKED_ARTIST]: his taste lifted it, for its PRIMARY artist, whom he really plays or likes ([likedEnough] on
 *    `TasteProfile.artistWeight`; never the genre or lane bonus), and never for a song the genre steer or the faith holds back;
 *  · [Kind.DISCOVER]: «Descubrir» is on and the artist is new to him (row 1219);
 *  · [Kind.SIMILAR]: anything else the infinite queue brings is the seed's own continuation (related radio and style gate).
 *
 * The infinite queue does not read the hour (row 1622's taste by hour is Inicio's mix only), so there is no «a esta hora».
 * Memory only, per queue; the artist name is for the screen and is never logged. Pure, no Android types.
 */
internal data class QueueReason(val kind: Kind, val artist: String? = null) {
    enum class Kind { CHAIN_SONG, CHAIN_ARTIST, LIKED_ARTIST, DISCOVER, SIMILAR }

    companion object {
        /** Reasons kept per queue (the queue's own songs); past it only those still in the queue stay. */
        const val CAP = 600

        /**
         * Review 2026-12-18: the least `TasteProfile.artistWeight` that is «te gusta». One full listen today weighs 1
         * (`AffinityEngine.buildProfile`); a saved song 0.2 (liked 0.4), a followed artist 0.6, a soft like 0.2, so no single
         * seed reaches it alone: it takes at least one recent full listen's worth of his own plays and likes.
         */
        const val LIKED_MIN_WEIGHT = 1.0

        fun likedEnough(weight: Double): Boolean = weight >= LIKED_MIN_WEIGHT

        /**
         * The one reason to show, most specific first. [chainSong]: the song itself was chained after the playing one;
         * [chainArtist]: one of its artists was (its display name); [likedArtist]: the artist the taste lifted it for;
         * [discover]: «Descubrir» on and an artist he does not know.
         */
        fun pick(chainSong: Boolean, chainArtist: String?, likedArtist: String?, discover: Boolean): QueueReason = when {
            chainSong -> QueueReason(Kind.CHAIN_SONG)
            !chainArtist.isNullOrBlank() -> QueueReason(Kind.CHAIN_ARTIST, chainArtist)
            !likedArtist.isNullOrBlank() -> QueueReason(Kind.LIKED_ARTIST, likedArtist)
            discover -> QueueReason(Kind.DISCOVER)
            else -> QueueReason(Kind.SIMILAR)
        }
    }
}
