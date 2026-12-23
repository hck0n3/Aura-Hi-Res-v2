package iad1tya.echo.music.reco

/**
 * Owner 2026-12-17 («me gustaría que la app pudiera investigar de todas las fuentes posibles para no cometer errores»): whether an
 * ARTIST is Christian or secular, voted by every source the app keeps, so the smart queue never mixes the two on one source's word.
 *
 * Strong sources: the iTunes genre most of the artist's albums carry ([GenreCache]), the genre of the artist's own iTunes record
 * ([GenreCache.artistSnapshot]), what the seed artist's own page or its encyclopaedia summary said ([SeedArtistStudy]) and the
 * artist's MusicBrainz tags ([ListenBrainzSimilar.faithSnapshot]). Medium: the Last.fm tags stored before 2026-12-04 (row 931).
 * Owner's decision: strong sources in conflict → unknown (never a boost, never a drop; row 999: unknown is never secular).
 * Pure except [stored]; no network anywhere, nothing logged here.
 */
object ArtistFaith {

    /** What each source says of one artist: true Christian, false secular, null nothing (not asked, or nothing said). */
    data class FaithEvidence(
        val itunesAlbums: Boolean? = null,
        val itunesArtist: Boolean? = null,
        /** The seed artist's page (its YouTube description or its own titles) or its encyclopaedia summary ([SeedArtistStudy]). */
        val study: Boolean? = null,
        val musicBrainz: Boolean? = null,
        val lastFm: Boolean? = null,
        /** Row 1725: the user's own «Es cristiana» / «No es cristiana» on a queue from this artist ([UserFaith]); it decides alone. */
        val user: Boolean? = null,
    ) {
        // Row 1720 (owner 2026-12-20, chose «Género de iTunes como pista débil»): iTunes files Christian rap and urban music under
        // «Hip-Hop/Rap» or «Urbano latino», so an ordinary iTunes genre is only a hint of «secular» (medium); a Christian genre
        // there stays strong.
        internal val strong: List<Boolean?> get() = listOf(itunesAlbums?.takeIf { it }, itunesArtist?.takeIf { it }, study, musicBrainz)
        internal val medium: List<Boolean?> get() = listOf(lastFm, itunesAlbums?.takeIf { !it }, itunesArtist?.takeIf { !it })
    }

    /**
     * Pure — the artist's faith: Christian when a strong source says so and no strong one says secular; secular when a strong source
     * says so and nothing (strong or medium) says Christian; strong sources in conflict → null. With no strong source, the medium
     * ones decide only when they agree (the stored Last.fm answer kept deciding alone before: rows 365/554).
     */
    fun vote(e: FaithEvidence): Boolean? {
        e.user?.let { return it }
        val strongChristian = e.strong.count { it == true }
        val strongSecular = e.strong.count { it == false }
        val mediumChristian = e.medium.count { it == true }
        val mediumSecular = e.medium.count { it == false }
        return when {
            strongChristian > 0 && strongSecular > 0 -> null
            strongChristian > 0 -> true
            strongSecular > 0 -> if (mediumChristian > 0) null else false
            mediumChristian > 0 && mediumSecular == 0 -> true
            mediumSecular > 0 && mediumChristian == 0 -> false
            else -> null
        }
    }

    /** Row 1671 — one source's answer as the log writes it: «c» Christian, «s» secular, «-» nothing. A flag, never a name. Pure. */
    fun flag(said: Boolean?): String = when (said) {
        true -> "c"
        false -> "s"
        null -> "-"
    }

    /** Row 1671 — every source's answer as the log writes it: «itunesAlbums=s itunesArtist=- study=- musicBrainz=s lastFm=-». Pure. */
    fun sourceFlags(e: FaithEvidence): String =
        "itunesAlbums=${flag(e.itunesAlbums)} itunesArtist=${flag(e.itunesArtist)} study=${flag(e.study)} " +
            "musicBrainz=${flag(e.musicBrainz)} lastFm=${flag(e.lastFm)}"

    /** Row 1720 review: only hints (medium sources) or nothing speak for the artist, so a strong source is worth asking. Pure. */
    fun onlyHints(e: FaithEvidence): Boolean = e.user == null && e.strong.all { it == null }

    /**
     * Row 2131 (owner 2026-12-22, «estoy escuchando Marcos Witt y la cola va a cambiar a Pepe Aguilar»): a Christian lane's fill
     * search («ranchera cristiana», «salsa cristiana») also brings secular singers, and row 503 took all it brought as Christian.
     * The search stops vouching when the artist is voted secular — by a strong source or the user, or by the iTunes hint alone
     * except where iTunes files Christian artists under an ordinary genre (rap and urban, row 1720). Unknown never revokes. Pure.
     */
    fun searchVouchRevoked(e: FaithEvidence, itunesGenre: String?): Boolean {
        if (vote(e) != false) return false
        if (!onlyHints(e)) return true
        val genre = itunesGenre?.lowercase()?.takeIf { it.isNotBlank() } ?: return false
        return URBAN_GENRE_WORDS.none { it in genre }
    }

    /** Row 1720: the iTunes genres where Christian rap and urban music are filed as if secular. */
    private val URBAN_GENRE_WORDS = listOf("hip-hop", "hip hop", "rap", "urban", "urbano", "reggaeton", "reggaetón", "trap")

    /** Pure: two strong sources disagree ([vote] is then null). For the counts in the log only. */
    fun strongConflict(e: FaithEvidence): Boolean = e.strong.any { it == true } && e.strong.any { it == false }

    /**
     * Pure — what an iTunes genre says of the faith: a Christian genre ([GenreLane.isChristianGenre]) → true; a plain «Gospel» /
     * «Christian» family that is not one → nothing; any other known genre → secular (the smart queue's rule since row 999).
     */
    fun fromGenre(genre: String?): Boolean? = when {
        genre.isNullOrBlank() -> null
        GenreLane.isChristianGenre(genre) -> true
        GenreLane.styleFamily(genre) == GenreLane.STYLE_WORSHIP -> null
        else -> false
    }

    /**
     * Row 2191 — what the artists YouTube lists next to a singer say of the singer's own faith. Christian: at least [CIRCLE_MIN] proven
     * Christian, a third of the list, and three for each one a strong source calls secular (iTunes' ordinary genre is only a hint: it
     * files Christian rap and salsa like any other). Secular (false): at least [CIRCLE_MIN] known, one of them by a strong
     * source, and not one Christian. Else null. Pure.
     */
    fun ofCircle(circle: List<FaithEvidence>): Boolean? {
        val christian = circle.count { vote(it) == true }
        val secular = circle.count { vote(it) == false }
        val provenSecular = circle.count { vote(it) == false && !onlyHints(it) }
        return when {
            christian >= CIRCLE_MIN && christian * 3 >= circle.size && provenSecular * 3 <= christian -> true
            christian == 0 && secular >= CIRCLE_MIN && provenSecular > 0 -> false
            else -> null
        }
    }

    const val CIRCLE_MIN = 3

    /**
     * Row 2191 (José «Papo» Rivera: 34 of the 64 songs of his radio left by their iTunes genre alone, the Christian ones) — [genres] as the
     * lane filter reads them, with every one of [artists] voted Christian marked so next to the genre iTunes gives. The [anchor]'s own reads
     * as Christian alone: its style is the exact gate's to judge, with every source. Pure.
     */
    fun laneGenres(
        genres: Map<String, String>,
        sources: Sources,
        lastFm: Map<String, Boolean>,
        artists: Collection<String>,
        anchor: String?,
    ): Map<String, String> {
        val marked = (artists + listOfNotNull(anchor)).distinct().filter { it.isNotBlank() && of(sources, lastFm, it) == true }.mapNotNull { name ->
            val genre = GenreLane.lookupGenre(genres, name)
            when {
                genre != null && GenreLane.isChristianGenre(genre) -> null
                genre == null || name == anchor -> name.trim().lowercase() to CHRISTIAN_GENRE
                else -> name.trim().lowercase() to "$genre · $CHRISTIAN_GENRE"
            }
        }
        return if (marked.isEmpty()) genres else genres + marked
    }

    private const val CHRISTIAN_GENRE = "Christian & Gospel"

    /** Everything stored about the artists' faith, read once per batch (keys as [ArtistStyleMemory.key] / [GenreCache]). */
    data class Sources(
        val itunesAlbums: Map<String, String> = emptyMap(),
        val itunesArtist: Map<String, String> = emptyMap(),
        val studyChristian: Map<String, Boolean> = emptyMap(),
        val studySecular: Map<String, Boolean> = emptyMap(),
        val musicBrainz: Map<String, Boolean> = emptyMap(),
        val user: Map<String, Boolean> = emptyMap(),
    )

    /** Pure: [artist]'s evidence from [sources] and the stored Last.fm answers ([lastFm], [ArtistTagStyles.christianSnapshot]). */
    fun evidence(sources: Sources, lastFm: Map<String, Boolean>, artist: String?): FaithEvidence {
        val key = ArtistStyleMemory.key(artist) ?: return FaithEvidence()
        return FaithEvidence(
            itunesAlbums = fromGenre(GenreLane.lookupGenre(sources.itunesAlbums, artist)),
            itunesArtist = fromGenre(GenreLane.lookupGenre(sources.itunesArtist, artist)),
            study = when {
                sources.studyChristian[key] == true -> true
                sources.studySecular[key] == true -> false
                else -> null
            },
            musicBrainz = sources.musicBrainz[key],
            lastFm = lastFm[key],
            user = sources.user[key],
        )
    }

    /** Pure: [artist]'s faith ([vote]) by [sources] and [lastFm]; null when unknown or in conflict. */
    fun of(sources: Sources, lastFm: Map<String, Boolean>, artist: String?): Boolean? = vote(evidence(sources, lastFm, artist))

    /** The stored [Sources] next to an iTunes snapshot the caller already holds ([itunesAlbums]). Disk only; off the main thread. */
    fun stored(context: android.content.Context, itunesAlbums: Map<String, String>): Sources = Sources(
        itunesAlbums = itunesAlbums,
        itunesArtist = runCatching { GenreCache.artistSnapshot(context) }.getOrDefault(emptyMap()),
        studyChristian = runCatching { SeedArtistStudy.christianSnapshot(context) }.getOrDefault(emptyMap()),
        studySecular = runCatching { SeedArtistStudy.secularSnapshot(context) }.getOrDefault(emptyMap()),
        musicBrainz = runCatching { ListenBrainzSimilar.faithSnapshot(context) }.getOrDefault(emptyMap()),
        user = runCatching { UserFaith.snapshot(context) }.getOrDefault(emptyMap()),
    )
}
