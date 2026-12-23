package iad1tya.echo.music.reco

import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.EventWithSong
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.dislike.DislikeStore
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

/**
 * On-device "taste model". Builds an explainable affinity profile purely from the local listening
 * history — every play weighted by how recently it happened (recency decay) and how much of the song
 * actually played (a track skipped after a few seconds counts AGAINST it, a full listen counts FOR it),
 * plus likes and "No me gusta". Nothing leaves the phone: fast, private, and easy to reason about.
 *
 * This is the single source of truth that Home, autoplay/radio, search ranking and smart shuffle all
 * reuse, so "more of what you like" means the same thing everywhere in the app.
 *
 * Phase 1 models per-artist affinity (the strongest signal) plus a light genre-lane nudge. Later phases
 * generalise the lanes and add context (time of day, novelty/exploration).
 */
object AffinityEngine {

    /** A play from this many days ago counts half as much as one today. */
    private const val HALF_LIFE_DAYS = 30.0

    /** Don't scan the entire history forever; the most recent N events dominate taste anyway. */
    private const val MAX_EVENTS = 3000

    /** Below this fraction of the song, a play is treated as a skip (negative signal). */
    private const val SKIP_PIVOT = 0.30

    /** Baseline weight given to each onboarding-selected genre so brand-new users still get genre affinity. */
    private const val ONBOARDING_GENRE_SEED = 2.0

    /** Weight each saved/imported library song contributes to taste (below an actual play; liked counts more). */
    private const val LIBRARY_SEED = 0.2
    private const val LIBRARY_LIKED_SEED = 0.4
    /** Max a single artist/name (resp. genre/lane) may gain from the library, so one big imported discography
     *  can't dominate the max-weight normalization and bury the artists you actually play most. */
    private const val LIBRARY_KEY_CAP = 2.0
    private const val LIBRARY_GENRE_CAP = 4.0

    /** Cap the library scan so a huge imported library (10k+) can't make profile-building pathological. */
    const val MAX_LIBRARY = 6000

    /** Weight each FOLLOWED/subscribed artist contributes to taste even with zero plays. Sits above a plain
     *  library import (0.2/0.4) and below a real recent play, so subscribing to an artist immediately shapes
     *  Home/radio/quick-picks — the "recommendations from artists you follow" the engine previously ignored. */
    private const val FOLLOWED_ARTIST_SEED = 0.6

    /** Max a single artist NAME may gain from the user's Last.fm history (top artists + loved tracks). A
     *  SECONDARY, opt-in cross-app seed: capped like the library so it can cold-start yet auto-normalizes
     *  BELOW real local plays once history exists (local stays primary). Merged into byName ONLY — Last.fm
     *  gives artist names, not YouTube ids, so it never touches maxArtistWeight (computed from byId). */
    private const val LASTFM_KEY_CAP = 2.0

    /** Row 720 — the most quick skips ([QuickSkipLog]) may take from one artist id/name: what a library import may
     *  give it, so a burst of skips while hunting for a song cannot bury an artist the user otherwise plays. */
    private const val QUICK_SKIP_KEY_CAP = LIBRARY_KEY_CAP

    /** Row 721 — what one «No me gusta» on a song takes from its primary artist: a fresh play skipped at second 0
     *  ([SKIP_PIVOT] mapped like any play, no hour boost); capped per key like the quick skips. Less, never AVOID. */
    internal const val DISLIKED_SONG_ARTIST_WEIGHT = SKIP_PIVOT / (1.0 - SKIP_PIVOT)
    private const val DISLIKED_SONG_KEY_CAP = LIBRARY_KEY_CAP

    /** What a like adds to each play of the liked song (fresh, no hour boost). */
    internal const val LIKE_PLAY_WEIGHT = 0.5

    /** Row 1675 — a soft like ([SoftLikeLog]: playlist, download, share, lyrics, replay, volume) is worth this share of a like. */
    internal const val SOFT_LIKE_FRACTION = 0.4
    internal const val SOFT_LIKE_WEIGHT = LIKE_PLAY_WEIGHT * SOFT_LIKE_FRACTION

    /** Row 1675 — the most soft likes may give one artist id/name: what a library import may give it. */
    private const val SOFT_LIKE_KEY_CAP = LIBRARY_KEY_CAP

    suspend fun buildProfile(
        events: List<EventWithSong>,
        disliked: DislikeStore.Disliked,
        now: Long = System.currentTimeMillis(),
        // Optional "artist name (lowercase) -> primary genre" map (from GenreCache/iTunes). When present,
        // the engine also learns per-genre affinity; when empty it falls back to artist + lane only.
        artistGenres: Map<String, String> = emptyMap(),
        // The user's onboarding genre picks (already mapped to iTunes genre names) — seeded as baseline
        // affinity so the first-run "¿Qué géneros te gustan?" step actually influences recommendations.
        onboardingGenres: List<String> = emptyList(),
        // The user's saved/imported library (Spotify + YouTube Music import, "Me gusta", etc.). These count
        // as taste even for songs never played yet, so Home/autoplay/shuffle reflect the WHOLE library the
        // user brought in — not only what they've happened to play inside the app.
        librarySongs: List<Song> = emptyList(),
        // The user's followed/subscribed artists (followedByUserAt != null). Seeded as a real taste signal even
        // for artists with no plays and no saved songs, so following an artist actually drives recommendations.
        followedArtists: List<ArtistEntity> = emptyList(),
        // External per-artist weights keyed by LOWERCASED artist NAME (the opt-in ListenBrainz taste import,
        // [ListenBrainzTasteSource]; it was Last.fm's until 2026-12-04). Merged into byName ONLY and capped, so it can never outrank real
        // local plays. Empty by default => zero behavior change.
        externalArtistWeights: Map<String, Double> = emptyMap(),
        // Row 720: the quick skips the history never recorded ([QuickSkipLog]). Empty => zero behavior change.
        quickSkips: List<QuickSkipLog.Entry> = emptyList(),
        // Row 721: the stored rows of the songs in disliked.songs, so a song's «No me gusta» also lowers its primary
        // artist a little. Empty => zero behavior change.
        dislikedSongs: List<Song> = emptyList(),
        // Row 1675: the soft likes ([SoftLikeLog]). Empty => zero behavior change.
        softLikes: List<SoftLikeLog.Entry> = emptyList(),
        // Row 1684: the artists pinned or forgotten in «Mi gusto» ([ArtistTasteEdits]). Empty => zero behavior change.
        tasteEdits: ArtistTasteEdits.Edits = ArtistTasteEdits.Edits(),
    ): TasteProfile {
        val byId = HashMap<String, Double>()
        val byName = HashMap<String, Double>()
        val lane = HashMap<String, Double>()
        val genre = HashMap<String, Double>()
        // 🔴 "NO ME GUSTA" AHORA ENSEÑA AL MODELO (punto 10 del dueño, 2026-09-17: "verificar el
        // algoritmo de predicción").
        //
        // El fallo: el disgusto era SOLO un filtro de salida. `score(song)` devolvía AVOID para una
        // canción/álbum/artista marcado, pero los pesos se seguían acumulando igual — y el peso es lo
        // que ve `scoreNames`, que es la ruta de TODO lo remoto: la radio infinita, los estantes de
        // Inicio y el aleatorio inteligente. O sea que un artista al que él le dio "No me gusta"
        // después de escucharlo mucho conservaba su afinidad alta y seguía puntuando como un favorito;
        // solo dejaba de verse allí donde alguien se acordaba de filtrar por id aparte.
        //
        // Y el filtro por id tiene un agujero real: en la radio es
        // `m.artists.none { it.id != null && it.id in disliked.artists }`, así que un candidato de
        // YouTube cuyo artista llega SIN id no se filtraba — y encima puntuaba alto por nombre.
        //
        // Aquí se arregla en el sitio donde el modelo se construye: una escucha de algo marcado no
        // suma NADA (ni al artista, ni a su género, ni a su carril), y los nombres de los artistas
        // marcados se guardan para que `scoreNames` los pueda hundir aunque no traigan id. Lo que no
        // cambia: el disgusto no RESTA (no se inventa un castigo retroactivo sobre lo demás), solo
        // deja de sumar — y las tres rutas de filtrado que ya existían siguen donde estaban.
        val dislikedArtistNames = HashSet<String>()
        fun isDislikedArtist(id: String, name: String): Boolean {
            val hard = id in disliked.artists
            if (hard && name.isNotBlank()) dislikedArtistNames.add(name.lowercase())
            return hard
        }
        val ln2 = ln(2.0)
        val nowHour = runCatching {
            Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).hour
        }.getOrDefault(12)

        events.asSequence().take(MAX_EVENTS).forEach { ews ->
            val ev = ews.event
            val song = ews.song
            val playedAt = runCatching {
                ev.timestamp.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }.getOrDefault(now)
            val ageDays = ((now - playedAt) / 86_400_000.0).coerceAtLeast(0.0)
            val decay = exp(-ln2 * ageDays / HALF_LIFE_DAYS)

            // Time-of-day context: what you play around THIS hour counts a bit more, so mornings feel
            // like mornings and nights like nights.
            val hourDist = runCatching { circularHourDistance(ev.timestamp.hour, nowHour) }.getOrDefault(12)
            val timeBoost = if (hourDist <= 3) 1.25 else 1.0

            val durMs = song.song.duration.takeIf { it > 0 }?.let { it.toLong() * 1000L } ?: 0L
            val completion = if (durMs > 0) (ev.playTime.toDouble() / durMs).coerceIn(0.0, 1.0) else 0.5
            // Map completion to a [-?..+1] quality: a skip (completion < SKIP_PIVOT) is negative, a full
            // listen is +1. This turns the play-time we already store into a free "skip" signal.
            val quality = (completion - SKIP_PIVOT) / (1.0 - SKIP_PIVOT)
            var w = decay * quality * timeBoost
            if (song.song.liked) w += decay * LIKE_PLAY_WEIGHT

            // Nada marcado con "No me gusta" alimenta el modelo (ver [dislikedArtistNames]): ni la
            // canción, ni su álbum, ni los artistas marcados — y si TODOS sus artistas lo están, el
            // carril tampoco, porque sería contar la misma escucha por la puerta de atrás.
            if (song.song.id in disliked.songs) return@forEach
            if (song.song.albumId?.let { it in disliked.albums } == true) return@forEach
            val usableArtists = song.artists.filterNot { isDislikedArtist(it.id, it.name) }
            if (song.artists.isNotEmpty() && usableArtists.isEmpty()) return@forEach
            usableArtists.forEach { a ->
                // Row 1684: what was learned before «Olvidar» no longer counts (the play stays in the history).
                if (tasteEdits.forgets(a.id, a.name, playedAt)) return@forEach
                byId.merge(a.id, w, Double::plus)
                if (a.name.isNotBlank()) {
                    byName.merge(a.name.lowercase(), w, Double::plus)
                    artistGenres[a.name.lowercase()]?.takeIf { it.isNotBlank() }?.let { g ->
                        genre.merge(g, w, Double::plus)
                    }
                }
            }
            GenreLane.laneOf(song.song.title, GenreLane.faithArtistText(song.artists.joinToString(" ") { it.name }))?.let { l ->
                lane.merge(l, w, Double::plus)
            }
        }

        // Row 720: a quick skip counts against its primary artist exactly as the play the history never recorded
        // would have ([quickSkipWeight]), capped per key. A marked song or artist feeds nothing, as above (row 285).
        if (quickSkips.isNotEmpty()) {
            val skipById = HashMap<String, Double>()
            val skipByName = HashMap<String, Double>()
            quickSkips.forEach { s ->
                if (s.songId in disliked.songs) return@forEach
                val id = s.artistId?.takeIf { it.isNotBlank() }
                val name = s.artistName?.takeIf { it.isNotBlank() }
                if (id != null && isDislikedArtist(id, name.orEmpty())) return@forEach
                if (tasteEdits.forgets(id, name, s.atMs)) return@forEach
                val w = quickSkipWeight(s, now, nowHour)
                if (w >= 0.0) return@forEach
                id?.let { skipById.merge(it, -w, Double::plus) }
                name?.let { skipByName.merge(it.lowercase(), -w, Double::plus) }
            }
            skipById.forEach { (k, v) -> byId.merge(k, -min(v, QUICK_SKIP_KEY_CAP), Double::plus) }
            skipByName.forEach { (k, v) -> byName.merge(k, -min(v, QUICK_SKIP_KEY_CAP), Double::plus) }
        }

        // Row 721: a disliked song lowers its primary artist by a bounded amount (the song itself stays AVOID in [score]).
        // An artist that is itself marked keeps the hard path (removed below, AVOID by name).
        if (dislikedSongs.isNotEmpty()) {
            val dislikeById = HashMap<String, Double>()
            val dislikeByName = HashMap<String, Double>()
            dislikedSongs.distinctBy { it.song.id }.forEach { s ->
                if (s.song.id !in disliked.songs) return@forEach
                val a = s.artists.firstOrNull() ?: return@forEach
                if (isDislikedArtist(a.id, a.name)) return@forEach
                if (tasteEdits.forgetsUndated(a.id, a.name)) return@forEach
                dislikeById.merge(a.id, DISLIKED_SONG_ARTIST_WEIGHT, Double::plus)
                if (a.name.isNotBlank()) dislikeByName.merge(a.name.lowercase(), DISLIKED_SONG_ARTIST_WEIGHT, Double::plus)
            }
            dislikeById.forEach { (k, v) -> byId.merge(k, -min(v, DISLIKED_SONG_KEY_CAP), Double::plus) }
            dislikeByName.forEach { (k, v) -> byName.merge(k, -min(v, DISLIKED_SONG_KEY_CAP), Double::plus) }
        }

        // Row 1675: a soft like adds a fraction of a like to the song's primary artist, decayed like a play, once per song and
        // day, capped per key. Never for what he marked «No me gusta», «No recomendar» or «Menos de esto».
        if (softLikes.isNotEmpty()) {
            val softById = HashMap<String, Double>()
            val softByName = HashMap<String, Double>()
            val zone = ZoneId.systemDefault()
            softLikes.distinctBy { it.songId to SoftLikeLog.dayOf(it.atMs, zone) }.forEach { s ->
                if (s.songId in disliked.songs || s.songId in disliked.softSongs) return@forEach
                // «No recomendar» is kept by artist id: without one it cannot be checked, so it adds nothing.
                val id = s.artistId?.takeIf { it.isNotBlank() } ?: return@forEach
                val name = s.artistName?.takeIf { it.isNotBlank() }
                if (isDislikedArtist(id, name.orEmpty())) return@forEach
                if (id in disliked.softArtists) return@forEach
                if (name != null && name.trim().lowercase() in disliked.softArtists) return@forEach
                if (tasteEdits.forgets(id, name, s.atMs)) return@forEach
                val ageDays = ((now - s.atMs) / 86_400_000.0).coerceAtLeast(0.0)
                val w = SOFT_LIKE_WEIGHT * exp(-ln2 * ageDays / HALF_LIFE_DAYS)
                softById.merge(id, w, Double::plus)
                name?.let { softByName.merge(it.lowercase(), w, Double::plus) }
            }
            softById.forEach { (k, v) -> byId.merge(k, min(v, SOFT_LIKE_KEY_CAP), Double::plus) }
            softByName.forEach { (k, v) -> byName.merge(k, min(v, SOFT_LIKE_KEY_CAP), Double::plus) }
        }

        // B4: seed taste from the saved/imported library. A song you saved but never played is a real
        // (if weaker) taste signal — so the AI works from the whole imported library, even on a fresh install
        // where there's no in-app play history yet. Liked songs weigh a bit more than plain imported ones.
        // We accumulate the library contribution separately and CAP it per key before merging, so a huge
        // imported discography of one artist can't inflate maxArtistWeight and crush the artists you play most.
        if (librarySongs.isNotEmpty()) {
            val libById = HashMap<String, Double>()
            val libByName = HashMap<String, Double>()
            val libGenre = HashMap<String, Double>()
            val libLane = HashMap<String, Double>()
            librarySongs.asSequence().take(MAX_LIBRARY).forEach { s ->
                val w = if (s.song.liked) LIBRARY_LIKED_SEED else LIBRARY_SEED
                // Misma regla que arriba: una canción guardada pero marcada no es una señal de gusto.
                if (s.song.id in disliked.songs) return@forEach
                if (s.song.albumId?.let { it in disliked.albums } == true) return@forEach
                val usable = s.artists.filterNot { isDislikedArtist(it.id, it.name) }
                if (s.artists.isNotEmpty() && usable.isEmpty()) return@forEach
                // Row 1684: a song saved after «Olvidar» counts again; one saved before (or with no date) does not.
                val savedAt = s.song.inLibrary?.let { t -> runCatching { t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull() }
                usable.forEach { a ->
                    if (if (savedAt != null) tasteEdits.forgets(a.id, a.name, savedAt) else tasteEdits.forgetsUndated(a.id, a.name)) return@forEach
                    libById.merge(a.id, w, Double::plus)
                    if (a.name.isNotBlank()) {
                        libByName.merge(a.name.lowercase(), w, Double::plus)
                        artistGenres[a.name.lowercase()]?.takeIf { it.isNotBlank() }?.let { g ->
                            libGenre.merge(g, w, Double::plus)
                        }
                    }
                }
                GenreLane.laneOf(s.song.title, GenreLane.faithArtistText(s.artists.joinToString(" ") { it.name }))?.let { l ->
                    libLane.merge(l, w, Double::plus)
                }
            }
            libById.forEach { (k, v) -> byId.merge(k, min(v, LIBRARY_KEY_CAP), Double::plus) }
            libByName.forEach { (k, v) -> byName.merge(k, min(v, LIBRARY_KEY_CAP), Double::plus) }
            libGenre.forEach { (k, v) -> genre.merge(k, min(v, LIBRARY_GENRE_CAP), Double::plus) }
            libLane.forEach { (k, v) -> lane.merge(k, min(v, LIBRARY_GENRE_CAP), Double::plus) }
        }

        // Seed onboarding genre picks: strong signal for a new user with no history, a light nudge once
        // real listening history accumulates (history weights grow past the seed over time).
        onboardingGenres.forEach { g -> if (g.isNotBlank()) genre.merge(g, ONBOARDING_GENRE_SEED, Double::plus) }

        // Seed followed/subscribed artists: a real taste signal even with zero plays, so subscribing to an
        // artist immediately shapes Home/radio/quick-picks (and its genre affinity when known via GenreCache).
        followedArtists.forEach { a ->
            // Seguido Y marcado: el disgusto es la señal más reciente y explícita de las dos.
            if (isDislikedArtist(a.id, a.name)) return@forEach
            // Row 1684: a follow from before «Olvidar» is forgotten with the rest; following again counts.
            val followedAt = (a.followedByUserAt ?: a.bookmarkedAt)?.let { t ->
                runCatching { t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()
            }
            if (if (followedAt != null) tasteEdits.forgets(a.id, a.name, followedAt) else tasteEdits.forgetsUndated(a.id, a.name)) return@forEach
            byId.merge(a.id, FOLLOWED_ARTIST_SEED, Double::plus)
            if (a.name.isNotBlank()) {
                byName.merge(a.name.lowercase(), FOLLOWED_ARTIST_SEED, Double::plus)
                artistGenres[a.name.lowercase()]?.takeIf { it.isNotBlank() }?.let { g ->
                    genre.merge(g, FOLLOWED_ARTIST_SEED, Double::plus)
                }
            }
        }

        // Secondary cross-app signal: fold the user's Last.fm history into per-NAME affinity ONLY (Last.fm gives
        // artist names, not YouTube ids). Capped per key like the library, so maxArtistWeight — computed from
        // byId ONLY (real local plays) — stays the yardstick: with local history these auto-normalize below it
        // (local primary); on a cold start they seed. Mirrors the LIBRARY_KEY_CAP merge shape above.
        externalArtistWeights.forEach { (k, v) ->
            if (tasteEdits.forgetsUndated(null, k)) return@forEach
            byName.merge(k, min(v, LASTFM_KEY_CAP), Double::plus)
        }

        // Los artistas marcados salen de los mapas por si algún otro camino los dejó entrar (una
        // colaboración donde el marcado es el secundario, por ejemplo), para que no queden pesos
        // fantasma que luego `scoreNames` leería como afinidad.
        disliked.artists.forEach { byId.remove(it) }
        dislikedArtistNames.forEach { byName.remove(it) }
        val maxW = byId.values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
        val maxG = genre.values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
        // Row 1684: a pinned artist weighs what the strongest artist weighs (a favourite everywhere taste ranks), measured before
        // the pins so they never move anyone else's score. «No me gusta», «No recomendar» and «Menos de esto» win over a pin.
        tasteEdits.pins.forEach { p ->
            val id = p.id
            val nameKey = ArtistTasteEdits.nameKey(p.name)
            if (id != null && id in disliked.artists) return@forEach
            if (nameKey != null && nameKey in dislikedArtistNames) return@forEach
            if ((id != null && id in disliked.softArtists) || (nameKey != null && nameKey in disliked.softArtists)) return@forEach
            if (id != null) byId[id] = maxOf(byId[id] ?: 0.0, maxW)
            if (nameKey != null) byName[nameKey] = maxOf(byName[nameKey] ?: 0.0, maxW)
        }
        return TasteProfile(
            byId, byName, lane, genre, artistGenres, disliked, maxW, maxG,
            dislikedArtistNames = dislikedArtistNames,
        )
    }

    /**
     * Row 720 — what one quick skip weighs: the same recency decay, time-of-day boost and completion → quality mapping
     * as a play in [buildProfile], never above zero (a skip never ADDS taste). Unknown duration = nothing heard.
     */
    internal fun quickSkipWeight(entry: QuickSkipLog.Entry, now: Long, nowHour: Int): Double {
        val ageDays = ((now - entry.atMs) / 86_400_000.0).coerceAtLeast(0.0)
        val decay = exp(-ln(2.0) * ageDays / HALF_LIFE_DAYS)
        val hour = runCatching { Instant.ofEpochMilli(entry.atMs).atZone(ZoneId.systemDefault()).hour }.getOrDefault(nowHour)
        val timeBoost = if (circularHourDistance(hour, nowHour) <= 3) 1.25 else 1.0
        val completion = if (entry.durationMs > 0) (entry.listenedMs.toDouble() / entry.durationMs).coerceIn(0.0, 1.0) else 0.0
        val quality = (completion - SKIP_PIVOT) / (1.0 - SKIP_PIVOT)
        return (decay * quality * timeBoost).coerceAtMost(0.0)
    }

    /** Smallest distance between two hours on a 24h clock (0..12). */
    private fun circularHourDistance(a: Int, b: Int): Int {
        val d = abs(a - b)
        return min(d, 24 - d)
    }
}

/**
 * Immutable snapshot of the user's taste. [score] / [scoreNames] return higher numbers for a better fit;
 * ~0 is neutral/unknown and a disliked item returns [AVOID] so it sinks to the bottom everywhere.
 */
class TasteProfile internal constructor(
    private val artistWeightById: Map<String, Double>,
    private val artistWeightByName: Map<String, Double>,
    private val laneWeight: Map<String, Double>,
    private val genreWeight: Map<String, Double>,
    private val artistGenres: Map<String, String>,
    private val disliked: DislikeStore.Disliked,
    private val maxArtistWeight: Double,
    private val maxGenreWeight: Double,
    /**
     * Nombres (en minúscula) de los artistas con "No me gusta" que el modelo llegó a ver mientras se
     * construía. Existen porque el disgusto duro se guarda por **id** y [scoreNames] solo tiene
     * nombres: sin esto, un candidato de YouTube cuyo artista llega sin id se colaba por las dos
     * puertas a la vez — no lo filtraba el id y puntuaba alto por nombre. Ver el comentario de
     * `dislikedArtistNames` en [AffinityEngine.buildProfile].
     */
    private val dislikedArtistNames: Set<String> = emptySet(),
    /** Row 2180: [score] and [scoreNames] read an artist with [artistShare]; only Inicio's copy ([forHome]) does. */
    private val easeTopArtist: Boolean = false,
) {
    /**
     * Row 2180: the same taste as Inicio ranks with it, where the most-heard artist no longer hides the others. The queue, «Pedir
     * música» and «Mi gusto» keep the plain one.
     */
    fun forHome(): TasteProfile = withTopArtistEased(true)

    /** Row 2180: [forHome] undone, for a sum over many songs, where the eased weights would let a big import win by bulk. */
    fun plain(): TasteProfile = withTopArtistEased(false)

    private fun withTopArtistEased(eased: Boolean): TasteProfile = TasteProfile(
        artistWeightById, artistWeightByName, laneWeight, genreWeight, artistGenres, disliked, maxArtistWeight, maxGenreWeight,
        dislikedArtistNames, easeTopArtist = eased,
    )

    /** Score a locally-known song (best signal: we have its real artist ids). */
    fun score(song: Song): Double {
        val e = song.song
        if (e.id in disliked.songs) return AVOID
        if (e.albumId != null && e.albumId in disliked.albums) return AVOID
        if (song.artists.any { it.id in disliked.artists }) return AVOID
        if (song.artists.any { it.name.trim().lowercase() in dislikedArtistNames }) return AVOID
        val names = song.artists.map { it.name }
        val raw = song.artists.maxOfOrNull {
            artistWeightById[it.id] ?: artistWeightByName[it.name.lowercase()] ?: 0.0
        } ?: 0.0
        var s = artistTerm(raw)
        s += genreScore(names)
        if (laneFits(e.title, names.joinToString(" "))) s += LANE_BONUS
        if (e.liked) s += LIKE_BONUS
        return s
    }

    /** Score a remote item (YouTube) by artist name + title, when we only have text. */
    fun scoreNames(artistNames: List<String>, title: String?): Double {
        // Marcado con "No me gusta" → al fondo, igual que en [score]. Es la única puerta por la que
        // un candidato remoto sin id de artista podía entrar como favorito.
        if (dislikedArtistNames.isNotEmpty() &&
            artistNames.any { it.trim().lowercase() in dislikedArtistNames }
        ) return AVOID
        val raw = artistNames.maxOfOrNull { artistWeightByName[it.lowercase()] ?: 0.0 } ?: 0.0
        var s = artistTerm(raw)
        s += genreScore(artistNames)
        if (laneFits(title, artistNames.joinToString(" "))) s += LANE_BONUS
        return s
    }

    /**
     * True when [name]'s artist is already part of the taste profile (a positive-weight key in the per-name
     * affinity map). The exploration quota uses the inverse — an artist we DON'T know — to reserve a slot for
     * discovery ([RadioQueueShaping.withExplorationQuota], 1 in 15; el "~1 de cada 5" que decía aquí es de dos
     * cadencias atrás y ya no existe, y además la continuación AUTOMÁTICA no aplica la cuota en absoluto desde
     * la orden del dueño de 2026-09-13 "que la cola infinita no cambie ni improvise"). Cold start (empty
     * profile) → nothing is known.
     */
    fun isKnownArtist(name: String): Boolean {
        if (name.isBlank()) return false
        // Un artista marcado no es "conocido" para la cuota de descubrimiento: sería reservarle un
        // hueco garantizado a lo que él ya dijo que no quiere.
        if (name.trim().lowercase() in dislikedArtistNames) return false
        return (artistWeightByName[name.lowercase()] ?: 0.0) > 0.0
    }

    /**
     * True when [name]'s artist left any trace in the profile: played, saved, followed, or only skipped or marked (a negative
     * weight, or «No me gusta»). The weekly discovery's «new artist» is one with none; [isKnownArtist] stays the positive-weight
     * rule of the exploration quota and «Conocido» (row 411).
     */
    fun hasHeardArtist(name: String): Boolean {
        if (name.isBlank()) return false
        if (name.trim().lowercase() in dislikedArtistNames) return true
        return (artistWeightByName[name.lowercase()] ?: 0.0) != 0.0
    }

    /**
     * Row 1681 (review 2026-12-18): the user's own weight for [name]'s artist, before any normalisation: what his plays, likes,
     * saved and followed artists, soft likes and Last.fm gave it, skips taken off ([AffinityEngine.buildProfile]); never the
     * genre or lane bonus. A full listen today adds 1. 0 for an unknown, blank or «No me gusta» artist.
     */
    fun artistWeight(name: String): Double {
        if (name.isBlank() || name.trim().lowercase() in dislikedArtistNames) return 0.0
        return artistWeightByName[name.lowercase()] ?: 0.0
    }

    /** Row 1684 — «Mi gusto»: what the model learned of one artist, normalised as [score] reads it (-1..1); 0 when nothing. */
    fun learnedArtistWeight(id: String?, name: String?): Double {
        if (id != null && id in disliked.artists) return 0.0
        val key = name?.trim()?.lowercase()
        if (key != null && key in dislikedArtistNames) return 0.0
        val raw = id?.let { artistWeightById[it] } ?: key?.let { artistWeightByName[it] } ?: 0.0
        return norm(raw)
    }

    /**
     * Row 721 — what «Menos de esto» takes from a Home candidate ([SoftDislikeRank]); 0 when nothing of it was marked. Row 2180: on
     * the scale of [forHome] too, so the same artists fall below an unknown one.
     */
    fun softPenalty(songId: String?, artistIds: List<String?>, artistNames: List<String>): Double =
        if (SoftDislikeRank.matches(disliked, songId, artistIds, artistNames)) {
            if (easeTopArtist) artistShare(SoftDislikeRank.HOME_PENALTY) else SoftDislikeRank.HOME_PENALTY
        } else {
            0.0
        }

    /** Affinity for the artist's real genre (Latin, Rock, Hip-Hop...), when known via GenreCache. */
    private fun genreScore(artistNames: List<String>): Double {
        if (genreWeight.isEmpty()) return 0.0
        val g = artistNames.firstNotNullOfOrNull { artistGenres[it.lowercase()] } ?: return 0.0
        val w = genreWeight[g] ?: return 0.0
        return genreBonus(w / maxGenreWeight)
    }

    private fun laneFits(title: String?, artistText: String): Boolean {
        val l = GenreLane.laneOf(title, GenreLane.faithArtistText(artistText)) ?: return false
        return (laneWeight[l] ?: 0.0) > 0
    }

    private fun artistTerm(w: Double): Double = norm(w).let { if (easeTopArtist) artistShare(it) else it }

    private fun norm(w: Double): Double =
        if (maxArtistWeight > 0) (w / maxArtistWeight).coerceIn(-1.0, 1.0) else 0.0

    companion object {
        const val AVOID = -1_000_000.0

        /** Row 2180: the taste Inicio last built, for the mood stations of its cards; null until its first load. */
        @Volatile
        var home: TasteProfile? = null

        /**
         * Row 2180: what an artist with [ratio] of the top artist's weight is worth on Inicio: the diminishing weight of [genreBonus].
         * Same order and bounds, the top artist unchanged; one with a tenth of its plays earns a third, which the jitter of the
         * shelves (0.08) no longer drowns. A mostly skipped artist (negative) is read as before.
         */
        internal fun artistShare(ratio: Double): Double = if (ratio > 0.0) kotlin.math.sqrt(ratio) else ratio

        private const val LANE_BONUS = 0.4
        private const val LIKE_BONUS = 0.35
        private const val GENRE_BONUS = 0.55

        /**
         * Owner 2026-12-18 («Menos peso al género dominante»): the bonus for a genre whose weight is [ratio] of the top genre's.
         * That weight sums every play of every artist of the genre, so it tracks the genre's share of listening, and read
         * linearly the most-heard genre took the whole bonus while one with a quarter of its plays took a quarter. The square
         * root is a diminishing weight: same order, same [0, GENRE_BONUS] bound and the top genre unchanged, but a quarter of
         * the plays now earns half the bonus (a ninth earns a third), so the other genres the user plays still surface.
         * A genre mostly skipped (negative) is read as before.
         */
        internal fun genreBonus(ratio: Double): Double {
            val r = ratio.coerceIn(-1.0, 1.0)
            return (if (r > 0.0) kotlin.math.sqrt(r) else r) * GENRE_BONUS
        }
    }
}
