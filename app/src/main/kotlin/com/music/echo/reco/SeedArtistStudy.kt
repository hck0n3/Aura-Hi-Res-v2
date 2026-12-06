package iad1tya.echo.music.reco

import android.content.Context

/**
 * Row ROWNE9A (owner 2026-12-06: «la cola inteligente infinita se desvía siempre; quiero que actúe como si tuviera IA activada.
 * Estaba escuchando dembow dominicano cristiano y se desvió a salsa secular»). iTunes files most Christian artists only as
 * «Christian & Gospel» ([MusicStyle.fromGenre] = no style, no family) and only artists near the user's library are looked up at
 * all, so the song a smart queue started from often had no style, no family and no faith: the queue then followed whatever
 * YouTube's first batch said. Once per queue the gate reads the SEED artist's own YouTube Music page (its songs and albums teach
 * [ArtistStyleMemory] / [ArtistLanguageMemory] as any title does) and remembers here when its page was read and whether the
 * page says the artist is Christian. One page per artist per [TTL_MS]; nothing is sent anywhere, nothing goes to the log.
 */
object SeedArtistStudy {
    private const val PREFS = "seed_artist_study"
    private const val READ_AT = "t:"
    private const val CHRISTIAN = "c:"

    /** A seed artist's page is read again after this long (owner's brief: about a week). */
    const val TTL_MS = 7L * 24 * 60 * 60 * 1000

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Pure: whether a page read at [readAt] still counts at [now]. */
    fun fresh(readAt: Long?, now: Long): Boolean = readAt != null && now - readAt in 0 until TTL_MS

    /** Whether [browseId]'s page was read less than [TTL_MS] ago. Off the main thread. */
    fun isFresh(context: Context, browseId: String, now: Long = System.currentTimeMillis()): Boolean =
        fresh(prefs(context).getLong(READ_AT + browseId, -1L).takeIf { it >= 0 }, now)

    /** artist key → true for the seed artists whose page said they are Christian. Off the main thread. */
    fun christianSnapshot(context: Context): Map<String, Boolean> =
        prefs(context).all.mapNotNull { (k, v) ->
            if (k.startsWith(CHRISTIAN) && v == true) k.removePrefix(CHRISTIAN) to true else null
        }.toMap()

    /** Remembers that [browseId]'s page was read now and what it said of [artist]'s faith; old read marks are dropped. */
    @Synchronized
    fun record(context: Context, browseId: String, artist: String, christian: Boolean, now: Long = System.currentTimeMillis()) {
        val p = prefs(context)
        val edit = p.edit()
        p.all.forEach { (k, v) -> if (k.startsWith(READ_AT) && !fresh(v as? Long, now)) edit.remove(k) }
        edit.putLong(READ_AT + browseId, now)
        ArtistStyleMemory.key(artist)?.let { key -> if (christian) edit.putBoolean(CHRISTIAN + key, true) else edit.remove(CHRISTIAN + key) }
        edit.apply()
    }

    private const val MUSIC_WORDS = "(musica|music|urbana|urbano|rap|rapero|rapera|rapper|hip hop|reggaeton|trap|dembow|salsa|merengue|" +
        "bachata|cumbia|rock|pop|cantante|singer|cantautor|cantautora|songwriter|artista|artist|banda|band|grupo|group|musico|musician)"

    // Spanish puts the faith after the music word («música urbana cristiana», «rapero cristiano», «música gospel»), English before it
    // («christian hip hop artist», «gospel singer») — so «the singer Christian …» or «el cantante Cristian …» (names) never match.
    private val CHRISTIAN_BIO = Regex("\\b$MUSIC_WORDS\\s+(cristian[oa]s?|gospel)\\b|\\b(christian|gospel)\\s+$MUSIC_WORDS\\b")

    /**
     * Pure: the artist's page description (usually its encyclopaedia summary) calls it a Christian / gospel act. Only a faith word
     * next to a music word counts: a name («Christian Nodal», «Cristian Castro»), a place («San Cristóbal») or a single word
     * never does (row 41).
     */
    fun christianBio(description: String?): Boolean {
        if (description.isNullOrBlank()) return false
        return CHRISTIAN_BIO.containsMatchIn(MusicStyle.fold(description))
    }

    /** Pure: the artist's own titles prove the faith with the share a collection needs (half of them say so, row 554). */
    fun christianCatalogue(texts: List<String>): Boolean =
        texts.isNotEmpty() && texts.count { GenreLane.laneOf(it) == GenreLane.CHRISTIAN } * 2 >= texts.size
}
