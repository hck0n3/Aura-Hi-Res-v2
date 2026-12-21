package iad1tya.echo.music.reco

/**
 * Row 526 (owner 2026-10-29: «necesito que mejores también las canciones sugeridas»). The «Canciones sugeridas» footer of a
 * playlist ranks YouTube's related songs by how many of the playlist's songs they are related to — it knew nothing about WHAT
 * the playlist is: a salsa list got a reggaeton «related» song, a Christian list a secular one, an English list a Spanish one,
 * and the last-resort backfill is simply «what you played lately».
 *
 * This reads the playlist like the smart queue reads a context (dominant style, language, faith) and says, for each candidate,
 * whether it FITS. The ranking is not replaced: candidates that fit keep their order and go first, the ones that plainly do not
 * go to the very end (never dropped — a section must not go empty — and a playlist too mixed to read is not judged at all).
 * Only POSITIVE evidence of a mismatch moves a song: an unknown style, language or artist is never held against it.
 */
object SuggestionFit {
    /** A song as the fit sees it: its own words, the artists credited and, when known and trustworthy, its year ([trustedYear]). */
    data class Entry(val title: String, val artists: List<String>, val album: String? = null, val year: Int? = null) {
        val primary: String? get() = artists.firstOrNull()
        val text: String get() = listOfNotNull(title, album).joinToString(" ")
    }

    /**
     * Owner 2026-12-16 («Mejorar lista … tiene que ser inteligente: género, años, artistas, idioma, religión»): what else is known of
     * the artists, read the way the smart queue reads it (keys = [ArtistStyleMemory.key]): the style and language learned from their
     * titles, the stored Last.fm faith tags and the seed-artist study. Empty = only the songs' own words and iTunes genres.
     */
    data class Knowledge(
        val styles: ArtistStyleMemory.Memory = emptyMap(),
        val languages: ArtistLanguageMemory.Memory = emptyMap(),
        val christianTags: Map<String, Boolean> = emptyMap(),
        val seedChristian: Map<String, Boolean> = emptyMap(),
        /**
         * Row 1410 (owner 2026-12-16: «merengue… se me desvía a salsa, bachata y cumbia», and «todas las funciones que tengan que ver con
         * música… también la Mezcla inteligente»): the artist's SUB-GENRE by stored tags — the Last.fm ones kept from before 2026-12-04
         * and MusicBrainz's ([ListenBrainzSimilar.styleSnapshot]) — read in the same order as the smart queue ([artistStyle]).
         */
        val lastFmStyles: Map<String, String> = emptyMap(),
        val musicBrainzStyles: Map<String, String> = emptyMap(),
        /**
         * Owner 2026-12-17 («investigar de todas las fuentes posibles»): the rest of what [ArtistFaith] votes with — the seed study's
         * secular marks, the artist's own iTunes record and its MusicBrainz faith tags.
         */
        val seedSecular: Map<String, Boolean> = emptyMap(),
        val itunesArtistGenres: Map<String, String> = emptyMap(),
        val musicBrainzFaith: Map<String, Boolean> = emptyMap(),
        /** Row 1725: the user's own «Es cristiana» / «No es cristiana» per artist ([UserFaith]); it outranks every other source. */
        val userFaith: Map<String, Boolean> = emptyMap(),
    )

    /** Row 1410 — everything stored about the artists, one read each (disk only, no network). Off the main thread. */
    fun storedKnowledge(context: android.content.Context): Knowledge = Knowledge(
        styles = runCatching { ArtistStyleMemory.snapshot(context) }.getOrDefault(emptyMap()),
        languages = runCatching { ArtistLanguageMemory.snapshot(context) }.getOrDefault(emptyMap()),
        christianTags = runCatching { ArtistTagStyles.christianSnapshot(context) }.getOrDefault(emptyMap()),
        seedChristian = runCatching { SeedArtistStudy.christianSnapshot(context) }.getOrDefault(emptyMap()),
        lastFmStyles = runCatching { ArtistTagStyles.snapshot(context) }.getOrDefault(emptyMap()),
        musicBrainzStyles = runCatching { ListenBrainzSimilar.styleSnapshot(context) }.getOrDefault(emptyMap()),
        seedSecular = runCatching { SeedArtistStudy.secularSnapshot(context) }.getOrDefault(emptyMap()),
        itunesArtistGenres = runCatching { GenreCache.artistSnapshot(context) }.getOrDefault(emptyMap()),
        musicBrainzFaith = runCatching { ListenBrainzSimilar.faithSnapshot(context) }.getOrDefault(emptyMap()),
        userFaith = runCatching { UserFaith.snapshot(context) }.getOrDefault(emptyMap()),
    )

    /** Owner 2026-12-17: [artist]'s faith as the smart queue votes it ([ArtistFaith.of]); null unknown or in conflict. Pure. */
    fun artistFaith(knowledge: Knowledge, genres: Map<String, String>, artist: String?): Boolean? = ArtistFaith.of(
        ArtistFaith.Sources(
            genres, knowledge.itunesArtistGenres, knowledge.seedChristian, knowledge.seedSecular, knowledge.musicBrainzFaith,
            user = knowledge.userFaith,
        ),
        knowledge.christianTags,
        artist,
    )

    /**
     * Row 1410 — the artist's style as the smart queue's gate reads it (`artistStyle` in ExactStyleGate.kt): stored Last.fm tags, else
     * what its titles taught ([ArtistStyleMemory]), else its MusicBrainz tags. Null when nothing is known. Pure.
     */
    fun artistStyle(knowledge: Knowledge, artist: String?): String? {
        val key = ArtistStyleMemory.key(artist)
        return key?.let { knowledge.lastFmStyles[it] } ?: ArtistStyleMemory.styleOf(knowledge.styles, artist)
            ?: key?.let { knowledge.musicBrainzStyles[it] }
    }

    class Profile(
        val target: StyleContinuity.Target,
        val ownArtists: Set<String>,
        val genres: Map<String, String>,
        /** Most of the songs whose faith is KNOWN are secular (the smart queue's rule): proven-Christian songs do not fit. */
        val secular: Boolean = false,
        val knowledge: Knowledge = Knowledge(),
        /**
         * Row 1430: a TASTE context's languages — every language the user really plays ([TASTE_LANGUAGE_SHARE]); a song whose KNOWN
         * language is none of them does not fit. Null outside taste contexts (they use [StyleContinuity.Target.language]).
         */
        val languages: Set<String>? = null,
    ) {
        /** The list says a style, a language or a faith. Its era alone does not make it readable: it only narrows those. */
        val active: Boolean get() = !target.styles.isNullOrEmpty() || target.language != null || target.christian ||
            !languages.isNullOrEmpty()
        /** Candidates are judged at all: a readable list, or one known to be secular. */
        val judges: Boolean get() = active || secular
    }

    const val MIN_SONGS = 4
    private const val STYLE_SHARE = 0.25
    private const val LANGUAGE_SHARE = 0.7
    private const val CHRISTIAN_SHARE = 0.6

    /**
     * Row 1412: the share a style needs to be one of the clusters of a TASTE context (what the user played lately: «Para ti», the
     * weekly discovery, the AI list) — the same as a mixed playlist ([StyleContinuity.COLLECTION_STYLE_FLOOR]): every style the user
     * really plays is kept, nothing in between is.
     */
    const val TASTE_STYLE_SHARE = StyleContinuity.COLLECTION_STYLE_FLOOR

    /**
     * Row 1430 (review of rows 1412-1413): in a TASTE context every language the user really plays is kept (a 75 % Spanish / 25 %
     * English listener keeps both), and the faith is judged only when the listening is clearly one way: proven Christian for at
     * least [TASTE_FAITH_SHARE] of the songs, or secular for at least that share of the songs whose faith is known.
     */
    const val TASTE_LANGUAGE_SHARE = StyleContinuity.COLLECTION_STYLE_FLOOR
    const val TASTE_FAITH_SHARE = 0.9

    /** The playlist's dominant style(s), language and faith; inactive (judges nothing) when it is too small or too mixed. Pure. */
    fun profileOf(
        playlist: List<Entry>,
        genres: Map<String, String>,
        name: String? = null,
        knowledge: Knowledge = Knowledge(),
        styleShare: Double = STYLE_SHARE,
        /** Row 1430: a taste context (what the user plays): every language they play, faith only when clearly one way. */
        taste: Boolean = false,
    ): Profile {
        val own = playlist.flatMap { it.artists }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        // Owner 2026-12-15 («debe saber de qué trata la lista»): a style the list's NAME states («Salsa romántica») counts
        // when the songs alone do not say one — unless the name is one of its own artists («Kid Rock», «Iggy Pop»).
        val nameLower = name?.trim()?.lowercase()
        val nameStyle = if (nameLower.isNullOrEmpty() || own.any { it.length >= 3 && nameLower.contains(it) }) null else MusicStyle.fromText(name)
        if (playlist.size < MIN_SONGS) {
            return Profile(StyleContinuity.Target(nameStyle?.let { setOf(it) }, null, christian = false), own, genres, knowledge = knowledge)
        }
        val styleCounts = HashMap<String, Int>()
        val languageCounts = HashMap<String, Int>()
        var christian = 0
        var knownSecular = 0
        for (e in playlist) {
            val style = StyleContinuity.trackStyle(
                e.text,
                artistStyle(knowledge, e.primary),
                GenreLane.lookupGenre(genres, e.primary),
            )
            if (style != null) styleCounts.merge(style, 1, Int::plus)
            languageOf(knowledge, e)?.let { languageCounts.merge(it, 1, Int::plus) }
            // Review 2026-12-16 (row 41): the song's own words or what is proven of its artist, never its name.
            // Owner 2026-12-17: what is proven of its artist is the vote of every stored source ([artistFaith]).
            val faith = artistFaith(knowledge, genres, e.primary)
            val christianEvidence = SeedArtistStudy.ownWordsChristian(e.text) || faith == true
            if (christianEvidence) christian++
            if (iad1tya.echo.music.playback.knownSecularFaith(christianEvidence, christianTag = faith, genre = null)) knownSecular++
        }
        val knownStyles = styleCounts.values.sum()
        val styles = if (knownStyles >= MIN_SONGS) {
            styleCounts.filter { (_, n) -> n >= 2 && n.toDouble() / knownStyles >= styleShare }.keys
        } else {
            emptySet()
        }
        val knownLanguages = languageCounts.values.sum()
        val language = if (taste) null else languageCounts.maxByOrNull { it.value }
            ?.takeIf { knownLanguages >= MIN_SONGS && it.value.toDouble() / knownLanguages >= LANGUAGE_SHARE }?.key
        val tasteLanguages = if (!taste || knownLanguages < MIN_SONGS) null else {
            languageCounts.filter { (_, n) -> n >= 2 && n.toDouble() / knownLanguages >= TASTE_LANGUAGE_SHARE }.keys.ifEmpty { null }
        }
        val isChristian = christian.toDouble() / playlist.size >= (if (taste) TASTE_FAITH_SHARE else CHRISTIAN_SHARE)
        // Same rule as the smart queue's seed (row 999): only a list whose KNOWN faith is mostly secular is secular.
        val secular = !isChristian && iad1tya.echo.music.playback.faithKnownSecular(knownSecular, christian) &&
            (!taste || knownSecular >= TASTE_FAITH_SHARE * (knownSecular + christian))
        // The list's years, one per album (three songs of one album are one piece of evidence), as the smart queue reads its era.
        val years = playlist.filter { it.year != null }
            .distinctBy { e -> e.album?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: "${e.title}\u0000${e.primary}" }
            .mapNotNull { it.year }
        val era = iad1tya.echo.music.playback.contextEraOf(years, iad1tya.echo.music.playback.CONTEXT_ERA_MIN_KNOWN)
        val chosenStyles = styles.ifEmpty { nameStyle?.let { setOf(it) } ?: emptySet() }
        return Profile(
            StyleContinuity.Target(chosenStyles.ifEmpty { null }, language, isChristian, era = era),
            own,
            genres,
            secular = secular,
            knowledge = knowledge,
            languages = tasteLanguages,
        )
    }

    /**
     * Row 1412 (owner 2026-12-16: «todas las funciones que tengan que ver con música actúen inteligente así mismo»): the profile of ONE
     * seed song — a «Para ti» seed, a weekly-discovery seed, the AI list's fallback seed — so the songs found from it keep its
     * sub-genre, language and faith: its known style ([StyleContinuity.trackStyle] with [artistStyle]), the language of its words or
     * its artist, its PROVEN faith (never a name, row 41) and its own artists. Nothing known = it judges nothing. Pure.
     * Row 1430: its language is its artist's learned one, unless at least two of its own words say one (a single title word is
     * not enough to judge a seed by: «Suavemente» says nothing about English).
     */
    fun seedProfile(seed: Entry, genres: Map<String, String>, knowledge: Knowledge = Knowledge()): Profile {
        val genre = GenreLane.lookupGenre(genres, seed.primary)
        val style = StyleContinuity.trackStyle(seed.text, artistStyle(knowledge, seed.primary), genre)
        val faith = artistFaith(knowledge, genres, seed.primary)
        val christian = SeedArtistStudy.ownWordsChristian(seed.text) || faith == true
        return Profile(
            StyleContinuity.Target(style?.let { setOf(it) }, seedLanguage(knowledge, seed), christian),
            seed.artists.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet(),
            genres,
            secular = !christian && iad1tya.echo.music.playback.knownSecularFaith(false, christianTag = faith, genre = null),
            knowledge = knowledge,
        )
    }

    /**
     * Row 1430 — the profile a seed's songs are judged by: the seed's own when it says a style, a language or a faith; else
     * (nothing known of it) only the LANGUAGE(S) and FAITH of the user's taste [taste], never its style clusters, so an unknown seed
     * of another style is not judged by the styles the user plays most. A seed known secular stays secular. Pure.
     */
    fun seedOrTaste(seed: Profile, taste: Profile): Profile {
        if (seed.active) return seed
        val secular = seed.secular || (taste.secular && !taste.target.christian)
        return Profile(
            StyleContinuity.Target(null, taste.target.language, christian = !seed.secular && taste.target.christian),
            seed.ownArtists,
            seed.genres,
            secular = secular,
            knowledge = seed.knowledge,
            languages = taste.languages,
        )
    }

    /**
     * Only the LANGUAGE(S) and FAITH of the user's taste [taste], never its style clusters: what a suggestion with no seed of its own
     * is judged by — [seedOrTaste] with a seed nothing is known of. Pure.
     */
    fun languageAndFaith(taste: Profile): Profile = seedOrTaste(
        Profile(StyleContinuity.Target(null, null, christian = false), emptySet(), taste.genres, knowledge = taste.knowledge),
        taste,
    )

    /**
     * Row 1432 — [profile] judging only the FAITH (and keeping its own artists): what the user's own forgotten favourites are judged by,
     * since a song the user played a lot is part of their real taste whatever its style or language. The faith of a taste profile is
     * judged only when the listening is clearly one way ([TASTE_FAITH_SHARE]). Pure.
     */
    fun faithOnly(profile: Profile): Profile = Profile(
        StyleContinuity.Target(null, null, profile.target.christian),
        profile.ownArtists,
        profile.genres,
        secular = profile.secular,
        knowledge = profile.knowledge,
    )

    /**
     * Review 2026-12-17 — [profile] with the faith the user corrected in the queue («Es cristiana» / «No es cristiana»): Christian, or
     * secular (proven-Christian songs do not fit); [christian] null = no correction, [profile] as it is. Pure.
     */
    fun withFaith(profile: Profile, christian: Boolean?): Profile = if (christian == null) profile else Profile(
        profile.target.copy(christian = christian),
        profile.ownArtists,
        profile.genres,
        secular = !christian,
        knowledge = profile.knowledge,
        languages = profile.languages,
    )

    /**
     * Row 1430 — [profile] judging only style and faith (no language): what a list too short to keep may take back, since a song of
     * another language may still be of the user's style; a known other style or faith stays out. Pure.
     */
    fun withoutLanguage(profile: Profile): Profile = Profile(
        profile.target.copy(language = null),
        profile.ownArtists,
        profile.genres,
        secular = profile.secular,
        knowledge = profile.knowledge,
    )

    /**
     * Row 1430 — the seed's language: two or more of its own words, else its artist's learned language. Pure.
     * Row 1436: the words are its TITLE's, without the credits in brackets («(feat. X)», «[con X]») that [TitleLanguage.detect] also
     * leaves out — neither the album nor a featured artist's name counts as one of its words.
     */
    private fun seedLanguage(knowledge: Knowledge, seed: Entry): String? {
        val title = seed.title.replace(TITLE_CREDIT_PAREN, " ").replace(TITLE_CREDIT_BRACKET, " ")
        val words = TitleLanguage.detect(title)?.takeIf { lang ->
            title.split(Regex("\\s+")).count { w -> w.isNotBlank() && TitleLanguage.detect(w) == lang } >= 2
        }
        return words ?: ArtistLanguageMemory.languageOf(knowledge.languages, seed.primary)
    }

    /**
     * Owner 2026-12-21: a song's language when it is sure — two or more words of its title, or (its words saying none) its artist's
     * learned language; a single title word says nothing. Pure.
     */
    private fun sureLanguageOf(knowledge: Knowledge, e: Entry): String? {
        val title = e.title.replace(TITLE_CREDIT_PAREN, " ").replace(TITLE_CREDIT_BRACKET, " ")
        val lang = TitleLanguage.detect(e.text) ?: return ArtistLanguageMemory.languageOf(knowledge.languages, e.primary)
        return lang.takeIf { title.split(Regex("\\s+")).count { w -> w.isNotBlank() && TitleLanguage.detect(w) == lang } >= 2 }
    }

    /** Row 1436: the same credits [TitleLanguage.detect] strips before reading a title. */
    private val TITLE_CREDIT_PAREN = Regex("\\((?:feat|ft|with|con)[^)]*\\)", RegexOption.IGNORE_CASE)
    private val TITLE_CREDIT_BRACKET = Regex("\\[(?:feat|ft|with|con)[^]]*]", RegexOption.IGNORE_CASE)

    /** A song's own words' language, else the language learned of its artist. Pure. */
    private fun languageOf(knowledge: Knowledge, e: Entry): String? =
        TitleLanguage.detect(e.text) ?: ArtistLanguageMemory.languageOf(knowledge.languages, e.primary)

    /**
     * The year a song is judged by: its album's (or its own) [year], unless the album is a compilation or a reissue, whose year
     * says nothing about when the song is from. Pure.
     */
    fun trustedYear(albumTitle: String?, year: Int?): Int? =
        iad1tya.echo.music.playback.songEraYear(
            albumTitle,
            iad1tya.echo.music.playlistimport.MusicRequestEra.trustworthyAlbumYear(albumTitle, year),
        )

    /**
     * Proven Christian, as the smart queue proves it: the vote of every stored source on the artist ([artistFaith]: iTunes, the stored
     * tags, the seed-artist study, MusicBrainz; a conflict proves nothing) — never a name or a word that merely contains a marker
     * (row 41: «Christian Nodal», «Cristian Castro»). Pure.
     */
    private fun provenChristian(profile: Profile, candidate: Entry): Boolean =
        artistFaith(profile.knowledge, profile.genres, candidate.primary) == true

    /**
     * MATCH when [candidate] plainly belongs to what [profile] reads (its style or language, one of the list's artists, a Christian
     * song in a Christian list), OFF when it plainly does not, else UNKNOWN. Only POSITIVE evidence counts either way: an unknown
     * style, language, year or faith is never held against a song, and a known year only orders. Pure.
     */
    fun verdictOf(profile: Profile, candidate: Entry): StyleContinuity.Verdict {
        if (!profile.judges) return StyleContinuity.Verdict.UNKNOWN
        val artist = candidate.primary?.trim()?.lowercase()
        val own = candidate.artists.any { it.trim().lowercase() in profile.ownArtists }
        if (own) return StyleContinuity.Verdict.MATCH
        // Row 1430: a taste context's languages — a KNOWN language the user does not play is off; unknown says nothing.
        val candidateLanguage = languageOf(profile.knowledge, candidate)
        val tasteLanguages = profile.languages?.takeIf { it.isNotEmpty() }
        if (tasteLanguages != null && candidateLanguage != null && candidateLanguage !in tasteLanguages) return StyleContinuity.Verdict.OFF
        val genre = MusicStyle.fromGenre(GenreLane.lookupGenre(profile.genres, candidate.primary))
        val verdict = StyleContinuity.verdict(
            profile.target,
            StyleContinuity.Candidate(
                textStyle = MusicStyle.fromText(candidate.text),
                learnedStyle = artistStyle(profile.knowledge, candidate.primary),
                genre = genre,
                language = candidateLanguage,
                ownArtist = false,
                fromSearch = false,
                // Review 2026-12-16: the era only ORDERS here, as in the smart queue ([outsideEra] in [order]); it never excludes.
                year = null,
            ),
        )
        if (verdict == StyleContinuity.Verdict.OFF) return StyleContinuity.Verdict.OFF
        // Owner 2026-12-21: a song whose own words say the list's style is still off in a KNOWN other language (the target's style
        // check returns before its language one); an unknown language says nothing.
        // A language read from one title word is not enough to judge it (row 1430, «Salsa dos» reads as Portuguese).
        val language = profile.target.language
        val sureLanguage = sureLanguageOf(profile.knowledge, candidate)
        if (language != null && sureLanguage != null && sureLanguage != language) return StyleContinuity.Verdict.OFF
        // Without a style or a language the target's MATCH says nothing (only its era was checked).
        val readsStyleOrLanguage = !profile.target.styles.isNullOrEmpty() || profile.target.language != null
        var result = when {
            readsStyleOrLanguage -> verdict
            tasteLanguages != null && candidateLanguage != null -> StyleContinuity.Verdict.MATCH
            else -> StyleContinuity.Verdict.UNKNOWN
        }
        // Faith: only a candidate KNOWN not to be Christian is held back from a Christian list.
        if (profile.target.christian && artist != null) {
            // Owner 2026-12-17: not when another strong source calls the artist Christian (a conflict is unknown, never dropped).
            // The smart queue's rule (`faithMismatchIds`): an artist voted secular is off unless the song's own words are Christian,
            // also when no iTunes genre is known of it (MusicBrainz, the seed study or the user's «No es cristiana» said it).
            if (artistFaith(profile.knowledge, profile.genres, candidate.primary) == false &&
                GenreLane.laneOf(candidate.title, candidate.album) != GenreLane.CHRISTIAN
            ) {
                return StyleContinuity.Verdict.OFF
            }
            // Ranked first only on the song's own words or what is proven of its artist, never its name (row 41).
            val christianSong = GenreLane.laneOf(candidate.title, candidate.album) == GenreLane.CHRISTIAN || provenChristian(profile, candidate)
            if (christianSong && result == StyleContinuity.Verdict.UNKNOWN) result = StyleContinuity.Verdict.MATCH
        }
        // ...and only a song PROVEN Christian is held back from a list known to be secular.
        if (profile.secular && provenChristian(profile, candidate)) return StyleContinuity.Verdict.OFF
        // A KNOWN year outside the list's era is never ranked first; an unknown one says nothing.
        if (result == StyleContinuity.Verdict.MATCH && outsideEra(profile, candidate)) result = StyleContinuity.Verdict.UNKNOWN
        return result
    }

    /** True when [candidate]'s known year is outside [profile]'s era. Pure. */
    private fun outsideEra(profile: Profile, candidate: Entry): Boolean {
        val era = profile.target.era ?: return false
        return candidate.year?.let { it !in era } == true
    }

    /**
     * Owner 2026-12-21 (chose «Solo las que encajan seguro»): [candidate] is KNOWN to fit — MATCH, and in a Christian list also one of
     * its artists, Christian in its own words or by a proven-Christian artist (a style or a language alone says nothing of the faith).
     * What the backfills of «Mejorar lista» take, since those songs have no relation to the list. Pure.
     */
    fun surelyFits(profile: Profile, candidate: Entry): Boolean {
        if (verdictOf(profile, candidate) != StyleContinuity.Verdict.MATCH) return false
        if (!profile.target.christian) return true
        return candidate.artists.any { it.trim().lowercase() in profile.ownArtists } ||
            GenreLane.laneOf(candidate.title, candidate.album) == GenreLane.CHRISTIAN || provenChristian(profile, candidate)
    }

    /** True unless [candidate] plainly does not belong to what [profile] reads. Pure. */
    fun fits(profile: Profile, candidate: Entry): Boolean = verdictOf(profile, candidate) != StyleContinuity.Verdict.OFF

    /**
     * [ids] with the songs that clearly fit (MATCH) first, then the unknown ones, then the ones that do not at the very end — each
     * group in the given order (the relatedness ranking). [group] keeps earlier groups ahead of later ones (a refresh's never-shown
     * songs ahead of the ones already shown). Pure.
     */
    fun order(profile: Profile, ids: List<String>, group: (String) -> Int = { 0 }, entryOf: (String) -> Entry?): List<String> {
        if (!profile.judges && profile.target.era == null) return ids
        val ranks = ids.associateWith { id ->
            when (entryOf(id)?.let { verdictOf(profile, it) }) {
                StyleContinuity.Verdict.MATCH -> 0
                StyleContinuity.Verdict.OFF -> 2
                else -> 1
            }
        }
        val outside = ids.filterTo(HashSet()) { id -> entryOf(id)?.let { outsideEra(profile, it) } == true }
        return ids.sortedWith(compareBy<String>({ group(it) }, { ranks[it] }, { it in outside }))
    }
}
