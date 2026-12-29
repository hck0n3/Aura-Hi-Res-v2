package iad1tya.echo.music.playlistimport

import com.music.innertube.YouTube
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.pages.ChartsPage
import iad1tya.echo.music.api.AiPlaylistConstraints
import iad1tya.echo.music.api.AiPlaylistService
import iad1tya.echo.music.api.TrackQuery
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.db.entities.PlaylistSongMap
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.models.toMediaMetadata
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap

/**
 * Orchestrates the AI text-to-playlist flow: ask the AI for a track list ([AiPlaylistService]),
 * resolve each track against the catalog ([SongResolver], shared with the JR importer), then persist
 * a new local playlist in a single transaction. Network + DB, so the DB/network integration is
 * manual-APK tested like the rest of the project — but the resolve orchestration itself
 * ([resolveBounded]) is pure/injected and unit-tested (AiPlaylistResolveBoundedTest).
 *
 * Tracks that do not resolve (invented titles, no catalog match) are omitted. If the AI is
 * unavailable or every track misses, this returns [EmptyResultException] — it does NOT invent a
 * playlist from a raw YouTube search of the prompt.
 */
object AiPlaylistGenerator {

    private const val MAX_NAME_LENGTH = 40

    /**
     * Hard ceiling on the whole AI phase. Bounds the pathological all-timeouts case so the dialog
     * can't spin for minutes holding the modem awake (battery/heat rule); on timeout we simply
     * treat AI as unavailable and build the non-AI playlist.
     *
     * Shared with [AiPlaylistPlaylistModifier], which bounds its own AI phase with the same budget.
     * Owner directive 2026-08-31 ("AI answers are VERY slow"): this budget is now measured from the
     * FIRST AI call of the whole flow — the ask, the resolve loop and the top-up all run inside the
     * SAME [AI_BUDGET_MS] window, so the worst case is 60s once, never 60s per phase stacked.
     */
    internal const val AI_BUDGET_MS = 90_000L

    /**
     * Concurrent resolves against YouTube Music. The resolve loop used to walk the AI proposals
     * one-by-one (each miss = a search round-trip ≈1s), which dominated the wait after the AI reply.
     * 4 keeps the burst bounded (battery/heat rule) while cutting a 12-track resolve from ~12s to
     * ~3s. Not higher: each resolve can fire up to 2 searches (song filter + video filter).
     */
    internal const val RESOLVE_CONCURRENCY = 4

    /**
     * Thin padding over the user's target (owner directive 2026-08-31: "AI answers are VERY slow").
     * The old 1.5× pad made Llama 70B generate ~50% more tracks — more output tokens, directly more
     * seconds on the slowest leg of the chain — to pre-absorb resolver misses that the row-198
     * anti-hallucination prompt + soloPrimaryMatch filter no longer produce in bulk: post-198 the
     * model returns fewer but REAL tracks, and the structured top-up exists for the rare shortfall.
     * +2 absorbs the odd resolver miss without paying 50% more latency on every single request.
     */
    internal const val PAD_OVER_TARGET = 2

    /**
     * Per-ask cap for ONE Worker round trip, inside the shared [AI_BUDGET_MS] window. Live probe
     * (2026-08-30, row 198): the Aura Worker answered 12 tracks in 17.5s ≈ fixed ~3s + ~1.2s/track.
     * A FLAT cap cannot serve both a 10-track ask (~18s) and a 30-track ask (~40s): flat-30s would
     * kill every 30-track playlist mid-JSON — a PRECISION regression the owner's directive forbids
     * ("not one gram of precision"). So the keyless cap SCALES with the ask ([keylessAskCapMs]):
     * base + per-track, clamped so at least [RESOLVE_RESERVE_MS] of the budget survives for the
     * resolve phase. Without any cap, a hung Worker burned the 90s client readTimeout against a
     * 60s budget: the user watched a dead spinner for the full minute. On cap the ask yields null
     * and the instant, honest "Generada sin IA" fallback runs (owner directive 2026-08-31).
     * The 50-track option exceeds the whole budget by physics (ask ~65s alone) — it failed under
     * the old code too (60s window), now it just fails 15s sooner.
     */
    internal const val AI_ASK_CAP_MS = 60_000L

    /** Fixed part of the keyless ask cap: Worker queue + KV + model load, measured ≈3s, padded. */
    internal const val ASK_BASE_MS = 25_000L

    /** Variable part: ~1.2s/track measured (17.5s for 12), padded to 1.5s/track. */
    internal const val ASK_PER_TRACK_MS = 2_000L

    /**
     * Budget share the resolve phase may always rely on. A 4-lane resolve of ~36 proposals runs in
     * ~9 waves ≈ 12s worst case; 15s leaves margin. The ask cap clamps to `AI_BUDGET_MS - this`.
     */
    internal const val RESOLVE_RESERVE_MS = 20_000L

    // 2026-09-14 (gpt-oss-120b): the top-up round only runs with at least this much budget left, so a
    // slow refill can never cancel the whole AI flow and throw a good first pass into "sin IA".
    internal const val MIN_TOP_UP_MS = 20_000L

    /**
     * Correa de la IA en "pedir música". No es el presupuesto de [AI_BUDGET_MS] (90 s): aquí la
     * búsqueda corre en paralelo y responde en uno o dos segundos, así que la IA solo vale la pena
     * mientras pueda llegar antes de que él se canse. 25 s cubre de sobra a un proveedor con clave
     * propia (2-6 s) y corta en seco al Worker atascado, que es lo que le arruinaba la función.
     */
    internal const val MUSIC_REQUEST_AI_LEASH_MS = 25_000L

    /**
     * Techo de la búsqueda en "pedir música". Son 1-3 peticiones a YouTube Music; si en 20 s no han
     * vuelto, la red está para pocas alegrías y es mejor decirlo que seguir girando.
     */
    internal const val MUSIC_REQUEST_SEARCH_BUDGET_MS = 20_000L

    /**
     * Owner audit 2026-12-17 (battery, data): the search usually answers in one or two seconds and the keyless Worker almost never
     * before it, so the keyless AI of a request with nothing to check is only started when the search has not answered after this
     * long (or answered nothing). With the user's own key the AI still starts at once: it can win the race (the hybrid of row 271).
     */
    internal const val MUSIC_REQUEST_AI_HEAD_START_MS = 3_000L

    /**
     * Cuántas listas se miran por filtro antes de elegir. Seis: más allá de eso el buscador ya está
     * devolviendo cosas que solo comparten una palabra con la petición, y mirarlas solo aumenta la
     * probabilidad de aceptar una que no toca.
     */
    internal const val PLAYLIST_CANDIDATES = 6

    /**
     * Cuántas candidatas se juntan antes de elegir. Sesenta salen de dos páginas de lista, que es lo
     * que ya se descarga de todas formas: el montón no cuesta red, cuesta memoria durante un segundo.
     * Más allá de esto ya no mejora la elección — solo se añaden candidatas que el propio origen
     * colocó al final por algo.
     */
    internal const val POOL_TARGET = 60

    /**
     * Cuántas listas se usan. Dos, no una: dos curadores distintos dan más variedad que uno, y las dos
     * han pasado la misma prueba. Tres empieza a mezclar criterios y el resultado deja de parecerse a
     * lo que pidió.
     */
    internal const val PLAYLISTS_USED = 2

    /**
     * Fila 361 — how long a request may wait for the per-song check's lookup (the iTunes genre) of artists
     * never seen before. Known artists cost nothing (cached); the lookups that miss
     * this window still land in the caches for the next request.
     */
    internal const val GATE_WAIT_MS = 2_500L

    /** Row 2215: the most the steps of one search wait for the AI notes, all together; always inside [SEARCH_STEPS_BUDGET_MS]. */
    private const val AI_NOTES_STEPS_WAIT_MS = 3_000L

    /** Row 2140: with the artists already known, the most the search waits for the AI notes; always inside [GATE_WAIT_MS]. */
    private const val AI_NOTES_WAIT_MS = 1_000L

    /**
     * Fila 364 — the network steps of the search stop here (well inside [MUSIC_REQUEST_SEARCH_BUDGET_MS]), so
     * the per-song check and the ranking always run on what was found instead of a timeout discarding it all.
     */
    internal const val SEARCH_STEPS_BUDGET_MS = 11_000L

    /** Row 435: how long the per-song year check may spend asking YouTube Music for album years. */
    internal const val ERA_LOOKUP_BUDGET_MS = 6_000L

    /** Owner 2026-12-22: how long the artist's catalogue or the radio behind a filter or the second option may take. */
    internal const val ALTERNATE_SOURCE_BUDGET_MS = 6_000L

    /** Doce horas. La taxonomía de estados de ánimo y géneros cambia como mucho cada varios meses. */
    internal const val MOODS_TTL_MS = 12 * 60 * 60 * 1000L

    @Volatile private var cachedMoods: List<com.music.innertube.pages.MoodAndGenres>? = null
    @Volatile private var cachedMoodsAt = 0L

    /** Scaled per-ask cap for the KEYLESS chain — see [AI_ASK_CAP_MS] for the rationale. */
    internal fun keylessAskCapMs(requestCount: Int): Long =
        (ASK_BASE_MS + ASK_PER_TRACK_MS * requestCount)
            .coerceAtMost(minOf(AI_ASK_CAP_MS, AI_BUDGET_MS - RESOLVE_RESERVE_MS))

    data class Result(
        val playlistId: String,
        val name: String,
        val total: Int,
        val resolved: Int,
        /** True when the AI chain failed and the playlist was built from search/radio, not AI. */
        val generatedWithoutAi: Boolean = false,
    )

    class EmptyResultException : Exception("No tracks could be resolved")

    /**
     * Lo que una petición produjo ANTES de decidir qué se hace con ello.
     *
     * Existe porque hay dos consumidores con necesidades distintas y una sola cadena que vale la pena
     * mantener: [generate] guarda una playlist en la biblioteca (y ahí el origen SÍ se etiqueta), y
     * [produce] solo quiere canciones para ponerlas a sonar.
     *
     * [fromAi] es para el LOG, no para la pantalla. Ver [produce].
     */
    data class Produced(
        val name: String,
        val songs: List<MediaMetadata>,
        val fromAi: Boolean,
        /**
         * Fila 462: set when the request was a backing track to sing ([MusicRequestKaraoke]). [MusicRequestKaraoke.Kind.SONG]
         * is a CLOSED list (the track and its alternatives): the caller does not top it up and the queue that follows must
         * not bring more karaoke of other songs.
         */
        val karaoke: MusicRequestKaraoke.Kind? = null,
        /** Row 651: the ONE artist the request named (and their channel, when known), for the queue that continues it. */
        val lockedArtist: String? = null,
        val lockedArtistId: String? = null,
        /** «Algo diferente»: the most played artist this request drew ([personalFromHistory]), for its later passes. */
        val discoverSeed: String? = null,
        /** Row 2354: the first song is the very one the request names; [named]: with its singer, and nothing else was asked for. */
        val pinned: Boolean = false,
        val named: Boolean = false,
    )

    /**
     * HÍBRIDO SILENCIOSO — la cadena completa, sin guardar nada y sin decir por dónde vino.
     *
     * 🔴 Orden del dueño (2026-09-17): *"puedes hacer un híbrido que lleve la IA y cuando no detecte
     * que la IA está disponible lo haga de manera gratuita sin IA, pero que no haga referencia si lo
     * hizo o no lo hizo con IA; cuando dé la respuesta a la hora de pedir música que solo entregue el
     * resultado"*.
     *
     * Y tiene razón para ESTE caso, aunque sea lo contrario de lo que hace [generate]. La etiqueta
     * "(sin IA)" nació de una queja concreta suya de 2026-09-03: una playlist GUARDADA que no se
     * parecía a lo que pidió quedaba en la biblioteca indistinguible de una curada, y la etiqueta es
     * lo que convierte esa sorpresa en información. Pedir música no guarda nada: suena y ya. Ahí la
     * etiqueta no informa de nada accionable — solo interrumpe con detalle de implementación a alguien
     * que pidió canciones.
     *
     * Lo que NO se pierde: el origen se registra en el log (`MUSIC_REQUEST source=…`). Sin esa línea,
     * si su Worker de Cloudflare se cayera, la función seguiría "funcionando" con la ruta de búsqueda
     * y **nadie se enteraría nunca** de que la IA lleva semanas muerta — que es exactamente cómo murió
     * Pollinations sin que nadie lo notara hasta sondearlo en vivo. Silencioso en pantalla no puede
     * significar invisible en el diagnóstico.
     *
     * No persiste NADA: ni playlist ni canciones. El reproductor guarda lo que hace falta al sonar.
     */
    suspend fun produce(
        database: MusicDatabase,
        prompt: String,
        count: Int,
        provider: String,
        apiKey: String,
        baseUrl: String,
        model: String,
        onResolveProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        /**
         * El perfil de gusto del usuario, o null. Lo construye el llamante **en paralelo** con esta
         * llamada (ver `MusicRequestViewModel`), así que no cuesta tiempo de espera; aquí solo se usa
         * para ELEGIR entre las candidatas que ya se han traído. Null = sin personalizar, y entonces
         * el resultado es exactamente el orden de origen.
         */
        taste: iad1tya.echo.music.reco.TasteProfile? = null,
        /**
         * Fila 361 — needed to CHECK each song (stored Last.fm tags/listeners, iTunes genres, learned styles). Null =
         * no per-song check, exactly as before.
         */
        context: android.content.Context? = null,
        /** Row 651: the artist an earlier pass of THIS request confirmed (top-up, second option) — held even if the search fails. */
        lockedArtist: String? = null,
        /** [Produced.discoverSeed] of an earlier pass of THIS request (top-up, second option): the list stays next to one artist. */
        discoverSeed: String? = null,
    ): Produced? {
        // Owner 2026-12-18: «nada en vivo» / «en vivo» ([MusicRequestLive]): refused live words leave the search, live songs the list.
        val live = MusicRequestLive.preference(prompt)
        if (live != null) timber.log.Timber.i("MUSIC_REQUEST live=%s", live)
        return produceAsked(
            database, MusicRequestLive.searchPrompt(prompt), count, provider, apiKey, baseUrl, model, onResolveProgress, taste, context,
            lockedArtist, discoverSeed, live,
        )
    }

    private suspend fun produceAsked(
        database: MusicDatabase,
        prompt: String,
        count: Int,
        provider: String,
        apiKey: String,
        baseUrl: String,
        model: String,
        onResolveProgress: (done: Int, total: Int) -> Unit,
        taste: iad1tya.echo.music.reco.TasteProfile?,
        context: android.content.Context?,
        lockedArtist: String?,
        discoverSeed: String?,
        live: MusicRequestLive.Pref?,
    ): Produced? {
        // Fila 361: what was really asked (styles, faith, language, year, count, "sin…", "parecido a…").
        val intent = MusicRequestIntent.parse(prompt)
        timber.log.Timber.i(
            "MUSIC_REQUEST intent: styles=%s christian=%b lang=%s year=%b era=%s best=%b count=%s excluded=%d like=%b",
            intent.styles.sorted().joinToString("+").ifEmpty { "none" },
            intent.christian,
            intent.language ?: "none",
            intent.year != null,
            intent.era ?: "none",
            intent.best,
            intent.count ?: "none",
            intent.excludedStyles.size + intent.excludedTerms.size,
            intent.likeArtist != null,
        )
        // Fila 462 (dueño 2026-10-19: «si necesito una canción en específico en karaoke, que la pueda pedir de ahí para que me
        // ponga la pista para que yo la pueda cantar»). A request for the BACKING TRACK of a song (or of an artist, or of a
        // style) has its own short ladder: it searches the karaoke / instrumental versions, keeps only those, and never
        // falls to the generic route — which filtered every karaoke out, read «amor» in «Amor Eterno» as a mood and filled
        // the list with the radio of the first track (more karaoke of OTHER songs).
        MusicRequestKaraoke.parse(prompt)?.let { ask ->
            val karaoke = withoutDisliked(produceKaraoke(ask, count), database, context)
            timber.log.Timber.i(
                "MUSIC_REQUEST source=karaoke kind=%s tracks=%d",
                karaoke?.karaoke?.name?.lowercase() ?: "none",
                karaoke?.songs?.size ?: 0,
            )
            return karaoke
        }
        val soloArtist = AiPlaylistConstraints.extractSoloArtist(intent.cleanPrompt) ?: lockedArtist
        val startedAt = System.currentTimeMillis()
        val racedRaw = personalFromHistory(database, prompt, count, taste, context, intent, discoverSeed) ?: produceRacing(
            database, prompt, count, soloArtist, provider, apiKey, baseUrl, model, onResolveProgress, taste,
            context, intent,
        )
        // Fila 361: the AI's songs are checked like the search's (the search checks its own inside).
        val racedClean = if (racedRaw != null && racedRaw.fromAi && context != null && soloArtist == null &&
            !iad1tya.echo.music.reco.AiMusic.asksForAi(prompt)
        ) {
            racedRaw.copy(
                songs = iad1tya.echo.music.reco.AiMusic.without(context, racedRaw.songs, "request_ai", keepIfNothingLeft = true) {
                    iad1tya.echo.music.reco.AiMusic.track(it)
                },
            )
        } else {
            racedRaw
        }
        val raced = if (racedClean != null && racedClean.fromAi && context != null) {
            val k = MusicRequestStyleGate.learn(
                context, racedClean.songs.mapNotNull { it.artists.firstOrNull()?.name }, GATE_WAIT_MS,
            )
            val o = MusicRequestStyleGate.judgeWithFallback(
                intent,
                racedClean.songs.map { mm ->
                    MusicRequestStyleGate.Cand(mm.id, mm.title, mm.album?.title, mm.artists.map { it.name })
                },
                verified = emptySet(),
                protectedIds = if (soloArtist != null) racedClean.songs.map { it.id }.toSet() else emptySet(),
                k = k,
                target = count,
            )
            MusicRequestStyleGate.log("ai", intent, o)
            val keep = o.keptIds.toHashSet()
            racedClean.copy(songs = racedClean.songs.filter { it.id in keep })
        } else {
            racedClean
        }
        // Fila 359 (dueño 2026-10-08): no instrumentals or karaoke tracks unless the request asks for them.
        // Here, on the way out, so the AI path, the search path and the background top-up all pass it.
        val produced = withoutDisliked(
            raced?.let { r ->
                val voiced = MusicRequestInstrumental.filter(prompt, r.songs)
                if (voiced.size != r.songs.size) {
                    timber.log.Timber.i("MUSIC_REQUEST dropped %d instrumental/karaoke tracks", r.songs.size - voiced.size)
                }
                val kept = MusicRequestLive.apply(live, voiced)
                if (kept.size != voiced.size) timber.log.Timber.i("MUSIC_REQUEST dropped %d live tracks", voiced.size - kept.size)
                if (kept.isEmpty()) null else r.copy(songs = kept)
            },
            database,
            context,
        )?.let { p -> if (p.pinned && p.songs.firstOrNull()?.id != raced?.songs?.firstOrNull()?.id) p.copy(pinned = false) else p }
        timber.log.Timber.i(
            "MUSIC_REQUEST source=%s tracks=%d tookMs=%d",
            when {
                produced == null -> "none"
                produced.fromAi -> "ai"
                else -> "search"
            },
            produced?.songs?.size ?: 0,
            System.currentTimeMillis() - startedAt,
        )
        return produced
    }

    /**
     * Owner 2026-12-22 — the songs of the ONE artist a request named, from their own catalogue ([requestArtistCatalogue]), with the
     * same exits as every route here: no instrumentals unless asked, the live preference, «No me gusta». Empty when YouTube gave
     * nothing. Network: call off the main thread.
     */
    suspend fun lockedArtistSongs(
        database: MusicDatabase,
        context: android.content.Context?,
        prompt: String,
        lock: RequestArtistTargets.Lock,
    ): List<MediaMetadata> {
        val intent = MusicRequestIntent.parse(MusicRequestLive.searchPrompt(prompt))
        // The catalogue carries no release year and comes in YouTube's order: years, «viejito» or «lo más nuevo» cannot be proven on it.
        if (intent.eraRange != null || intent.year != null || intent.era != null) return emptyList()
        val songs = withTimeoutOrNull(ALTERNATE_SOURCE_BUDGET_MS) { iad1tya.echo.music.playback.requestArtistCatalogue(lock) }
            .orEmpty()
            .mapNotNull { it.metadata }
            .filterNot { mm ->
                MusicRequestIntent.mentionsExcluded(intent, (listOfNotNull(mm.title, mm.album?.title) + mm.artists.map { it.name }).joinToString(" "))
            }
            // What this request served in the last minutes goes last: another filter or the second option brings other songs first.
            .sortedBy { MusicRequestRecents.isRecent(it.id) }
        return finished(database, context, prompt, songs)
    }

    /**
     * Owner 2026-12-22 («que tenga la capacidad de darme las dos opciones siempre») — the last source of the second option, when
     * two passes of the request brought nothing new: the catalogue of the artist it is locked to, else the radio of [seeds] (songs
     * of the first list). From a radio only the songs PROVEN to fit what was asked stay when it names something checkable (style,
     * faith by the artist's iTunes genre, language, an exclusion); a request for years never uses the radio, whose songs carry no
     * year: a radio of Christian songs never brings a secular one in.
     */
    suspend fun alternateFallback(
        database: MusicDatabase,
        context: android.content.Context?,
        prompt: String,
        lock: RequestArtistTargets.Lock?,
        seeds: List<MediaMetadata>,
    ): List<MediaMetadata> {
        if (lock != null) return lockedArtistSongs(database, context, prompt, lock)
        val intent = MusicRequestIntent.parse(MusicRequestLive.searchPrompt(prompt))
        // A radio item carries no release year: the years asked for («de los 80», «viejito», «lo nuevo») cannot be proven on it.
        if (intent.eraRange != null || intent.year != null || intent.era != null) return emptyList()
        val found = ArrayList<MediaMetadata>()
        withTimeoutOrNull(ALTERNATE_SOURCE_BUDGET_MS) {
            for (seed in seeds) {
                YouTube.next(WatchEndpoint(videoId = seed.id, playlistId = "RDAMVM${seed.id}")).getOrNull()?.items.orEmpty()
                    .filter { it.id != seed.id }
                    .forEach { found += it.toMediaMetadata() }
            }
        }
        val radio = found.distinctBy { it.id }.let { all ->
            if (context == null || iad1tya.echo.music.reco.AiMusic.asksForAi(prompt)) all
            else iad1tya.echo.music.reco.AiMusic.without(context, all, "request_radio") { iad1tya.echo.music.reco.AiMusic.track(it) }
        }
        if (radio.isEmpty()) return emptyList()
        val checked = if (!intent.checkable) {
            radio
        } else {
            if (context == null) return emptyList()
            val k = MusicRequestStyleGate.learn(context, radio.mapNotNull { it.artists.firstOrNull()?.name }, GATE_WAIT_MS)
            val o = MusicRequestStyleGate.judge(
                intent,
                radio.map { mm -> MusicRequestStyleGate.Cand(mm.id, mm.title, mm.album?.title, mm.artists.map { it.name }) },
                verified = emptySet(),
                protectedIds = emptySet(),
                k = k,
                minMatches = 1,
                popularity = MusicRequestStyleGate.Popularity.KNOWN_LOW_ONLY,
            )
            MusicRequestStyleGate.log("alternate", intent, o)
            // The gate does not judge faith (its target is inactive without a style or a language): a Christian request keeps
            // only the artists iTunes files as Christian.
            radio.filter { mm ->
                mm.id in o.confirmedIds && (
                    !intent.christian ||
                        iad1tya.echo.music.reco.GenreLane.lookupGenre(k.genres, mm.artists.firstOrNull()?.name)
                            ?.let { iad1tya.echo.music.reco.GenreLane.isChristianGenre(it) } == true
                    )
            }
        }
        return finished(database, context, prompt, checked)
    }

    /** The exits every route of «Pedir música» passes ([produceAsked]): instrumentals, the live preference, «No me gusta». */
    private suspend fun finished(
        database: MusicDatabase,
        context: android.content.Context?,
        prompt: String,
        songs: List<MediaMetadata>,
    ): List<MediaMetadata> {
        if (songs.isEmpty()) return songs
        val kept = MusicRequestLive.apply(MusicRequestLive.preference(prompt), MusicRequestInstrumental.filter(prompt, songs))
        if (kept.isEmpty()) return kept
        return withoutDisliked(Produced(name = prompt, songs = kept, fromAi = false), database, context)?.songs.orEmpty()
    }

    /**
     * Owner audit 2026-12-17: «No me gusta» / «No recomendar» hold on every route of «Pedir música» (search, AI, a named song,
     * karaoke, «lo que más escucho»), not only through the taste ranking of the search: a disliked song (or the same song under
     * another id), album or artist never comes out; an artist without a channel id is matched by name. Null when nothing is left.
     */
    private suspend fun withoutDisliked(
        produced: Produced?,
        database: MusicDatabase,
        context: android.content.Context?,
    ): Produced? {
        if (produced == null || context == null) return produced
        val d = runCatching { iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(context).snapshot() }.getOrNull()
            ?: return produced
        if (d.songs.isEmpty() && d.artists.isEmpty() && d.albums.isEmpty() && d.songKeys.isEmpty()) return produced
        val names = if (d.artists.isEmpty()) {
            emptySet()
        } else {
            runCatching { iad1tya.echo.music.releaseradar.dislikedArtistNames(database, d) }.getOrDefault(emptySet())
        }
        val kept = produced.songs.filterNot { mm ->
            iad1tya.echo.music.dislike.DislikeMatch.isDisliked(
                d, mm.id, mm.artists.map { it.id }, mm.album?.id, mm.title, mm.artists.firstOrNull()?.name,
            ) || mm.artists.any { it.id == null && it.name.trim().lowercase() in names }
        }
        if (kept.size != produced.songs.size) {
            timber.log.Timber.i("MUSIC_REQUEST dropped %d disliked tracks", produced.songs.size - kept.size)
        }
        return if (kept.isEmpty()) null else produced.copy(songs = kept)
    }

    /**
     * Fila 462 — the backing track(s) of what the user wants to sing. Searches the karaoke wording first (songs AND videos:
     * most karaoke channels upload videos, not songs), the other kind of track and the «backing track» wording only while the
     * list is thin, and playlists of karaoke only for an artist or a style. What is kept, and in which order, is decided by
     * [MusicRequestKaraoke.select] (pure, tested): only backing tracks, the exact one first, never the original.
     *
     * No per-song style check (a karaoke channel's artist says nothing about the style), no [MusicRequestRecents] for ONE song
     * (asking the same track again must return the same track), and no AI (its titles cannot be verified as backing tracks).
     * Returns null when no backing track was found — an honest «no encontré nada», not the original song.
     */
    private suspend fun produceKaraoke(ask: MusicRequestKaraoke.Ask, count: Int): Produced? {
        val target = count.coerceAtLeast(1)
        return try {
            withTimeoutOrNull(MUSIC_REQUEST_SEARCH_BUDGET_MS) { karaokeSearch(ask, target) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            timber.log.Timber.w("MUSIC_REQUEST karaoke failed: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
            null
        }
    }

    private suspend fun karaokeSearch(ask: MusicRequestKaraoke.Ask, target: Int): Produced? = coroutineScope {
        val deadline = System.currentTimeMillis() + SEARCH_STEPS_BUDGET_MS
        fun inBudget(): Boolean = System.currentTimeMillis() < deadline
        val pool = ArrayList<SongItem>()
        val seen = HashSet<String>()
        fun absorb(items: List<SongItem>) {
            for (item in items) if (pool.size < POOL_TARGET * 2 && seen.add(item.id)) pool += item
        }
        suspend fun searchTracks(query: String) {
            val songs = async { YouTube.search(query, YouTube.SearchFilter.FILTER_SONG).getOrNull()?.items?.filterIsInstance<SongItem>().orEmpty() }
            val videos = async { YouTube.search(query, YouTube.SearchFilter.FILTER_VIDEO).getOrNull()?.items?.filterIsInstance<SongItem>().orEmpty() }
            absorb(songs.await())
            absorb(videos.await())
        }
        // Wider than the final list for an artist / a style: the recents rule below may take some out.
        val wide = if (ask.styleOnly) maxOf(target * 2, 20) else maxOf(target, MusicRequestKaraoke.SONG_LIST_MAX)
        fun pick() = MusicRequestKaraoke.select(ask, pool, wide) { item ->
            MusicRequestKaraoke.Cand(item.title, item.album?.name, item.artists.map { it.name })
        }
        fun thin(p: MusicRequestKaraoke.Pick<SongItem>): Boolean = when (p.kind) {
            MusicRequestKaraoke.Kind.SONG -> p.ordered.size < 3
            null -> true
            else -> p.ordered.size < minOf(target, 10)
        }

        searchTracks(ask.query)
        var picked = pick()
        if (thin(picked) && inBudget()) {
            searchTracks(ask.altQuery)
            picked = pick()
        }
        if (thin(picked) && inBudget()) {
            searchTracks(ask.backingQuery)
            picked = pick()
        }
        // An artist or a style: the playlists PEOPLE made of karaoke for it, and only their backing tracks pass the selection.
        if ((ask.styleOnly || picked.kind != MusicRequestKaraoke.Kind.SONG) && thin(picked) && inBudget()) {
            val listQuery = "${ask.subject} karaoke"
            val playlists = ArrayList<PlaylistItem>()
            YouTube.search(listQuery, YouTube.SearchFilter.FILTER_FEATURED_PLAYLIST).getOrNull()
                ?.items?.filterIsInstance<PlaylistItem>()?.take(2)?.let { playlists += it }
            YouTube.search(listQuery, YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST).getOrNull()
                ?.items?.filterIsInstance<PlaylistItem>()?.take(2)?.let { playlists += it }
            for (pl in playlists.distinctBy { it.id }) {
                if (!inBudget()) break
                YouTube.playlist(pl.id).getOrNull()?.songs?.let { absorb(it) }
            }
            picked = pick()
        }
        val kind = picked.kind
        var items = picked.ordered
        if (kind == null || items.isEmpty()) {
            timber.log.Timber.i("MUSIC_REQUEST karaoke: pool=%d, no backing track found", pool.size)
            return@coroutineScope null
        }
        if (kind == MusicRequestKaraoke.Kind.SONG) {
            items = items.take(minOf(target, MusicRequestKaraoke.SONG_LIST_MAX))
        } else {
            // Variety across requests, as with any other topic ([MusicRequestRecents]); a one-song list is exempt.
            val fresh = items.filter { !MusicRequestRecents.isRecent(it.id) }
            items = (if (fresh.size >= 3) fresh else items).take(target)
            MusicRequestRecents.markServed(items.map { it.id })
        }
        timber.log.Timber.i("MUSIC_REQUEST karaoke kind=%s pool=%d picked=%d", kind.name.lowercase(), pool.size, items.size)
        Produced(
            name = MusicRequestKaraoke.label(ask, kind, picked.best?.title, MAX_NAME_LENGTH),
            songs = items.map { it.toMediaMetadata() },
            fromAi = false,
            karaoke = kind,
        )
    }

    /**
     * 🔴 QUIEN ESTÉ LISTO, MANDA — la escalera de "pedir música", que corre en PARALELO en vez de en
     * fila (dueño, 2026-09-17: *"nunca funcionó […] y que el máximo de canciones que busque sean 10
     * para que responda más rápido"*).
     *
     * La escalera en fila de [produceInternal] es correcta para GUARDAR una playlist y es un desastre
     * para pedir música: primero agota hasta [AI_BUDGET_MS] (90 s) esperando a la IA y solo entonces
     * empieza a buscar — así que con el Worker lento o caído él se quedaba mirando un indicador
     * durante minuto y medio antes de ver nada. Eso es lo que vivió como "nunca funcionó".
     *
     * Aquí las dos rutas salen a la vez y gana **la que esté lista**, con el desempate a favor de la
     * IA:
     *  · la búsqueda tarda uno o dos segundos → normalmente responde ella, que es la velocidad que
     *    pidió;
     *  · si la IA contesta ANTES (pasa con clave propia y un proveedor rápido), manda la IA, que es
     *    el híbrido que él encargó — y se sigue sin decir cuál fue;
     *  · si la búsqueda vuelve vacía, entonces sí se espera a la IA hasta [MUSIC_REQUEST_AI_LEASH_MS],
     *    porque ahí esperar es la única opción que queda antes de decir "no encontré nada".
     *
     * [generate] NO usa esto: guardar una playlist de IA es otra promesa, más lenta a propósito, y él
     * no se ha quejado de ella.
     */
    private suspend fun produceRacing(
        database: MusicDatabase,
        prompt: String,
        target: Int,
        soloArtist: String?,
        provider: String,
        apiKey: String,
        baseUrl: String,
        model: String,
        onResolveProgress: (done: Int, total: Int) -> Unit,
        taste: iad1tya.echo.music.reco.TasteProfile?,
        context: android.content.Context?,
        intent: MusicRequestIntent.Intent,
    ): Produced? = coroutineScope {
        // Fila 361: when the request names something the search can CHECK on every song (a style, Christian
        // content, a language, an exclusion), the search answers and is checked; the AI — whose titles nobody
        // can verify — is only asked if the search finds nothing. Saves a slow Worker call (battery, data).
        val searchFirst = intent.checkable
        val aiHeadStart = apiKey.isBlank()
        val aiJob = if (searchFirst) {
            null
        } else {
            async(start = if (aiHeadStart) kotlinx.coroutines.CoroutineStart.LAZY else kotlinx.coroutines.CoroutineStart.DEFAULT) {
                runCatching {
                    withTimeoutOrNull(MUSIC_REQUEST_AI_LEASH_MS) {
                        aiFlow(database, prompt, target, soloArtist, provider, apiKey, baseUrl, model, onResolveProgress)
                    }
                }.getOrNull()
            }
        }
        // Started by this timer, or at once by the await below when the search answered nothing.
        val aiStarter = aiJob?.takeIf { aiHeadStart }?.let { job ->
            launch {
                kotlinx.coroutines.delay(MUSIC_REQUEST_AI_HEAD_START_MS)
                job.start()
            }
        }
        val searchOutcome = try {
            withTimeoutOrNull(MUSIC_REQUEST_SEARCH_BUDGET_MS) {
                searchFallbackPlaylist(prompt, soloArtist, target, taste, context, intent)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            timber.log.Timber.w("MUSIC_REQUEST search failed: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
            null
        }
        aiStarter?.cancel()
        val search = searchOutcome?.songs.orEmpty()
        if (searchOutcome == null) timber.log.Timber.w("MUSIC_REQUEST search gave no result (timeout or failure)")
        // Row 651: the artist the request named (confirmed by the search, or named by the phrase) holds whichever route
        // answers, and travels with the result so the queue that continues it stays on that artist.
        val lock = searchOutcome?.let { o -> o.lockedArtist?.let { RequestArtistTargets.Lock(it, o.lockedArtistId) } }
            ?: soloArtist?.takeIf { searchOutcome?.named != true }?.let { RequestArtistTargets.Lock(it, null) }
        // The search already kept only that artist; the AI's titles are checked here.
        fun lockedAi(p: Produced?): Produced? = if (p == null || lock == null) p else p.copy(
            songs = p.songs.filter { mm -> RequestArtistTargets.admits(lock, mm.artists.map { it.name to it.id }) },
            lockedArtist = lock.name,
            lockedArtistId = lock.id,
        )

        // QUE NO IMPROVISE (dueño, 2026-09-17), y aquí está la regla que lo decide entre las dos
        // rutas: cuando la petición trae algo **comprobable** — una década o un idioma — gana la ruta
        // que lo ha COMPROBADO. La búsqueda llega por una lista cuyo título nombra esa década/idioma
        // ([MusicRequestMatch]); la IA devuelve títulos y artistas sin año ni idioma marcado, así que
        // nadie puede verificar que sean de los 80 o que estén en inglés: con un modelo flojo, "80s"
        // se convierte en "lo que al modelo le suena a antiguo", e "inglés" en lo que el modelo haya
        // entendido. Sigue sin decirse cuál de las dos fue — el híbrido es de dónde salen las
        // canciones, no de qué se le cuenta a él.
        //
        // Auditoría del algoritmo (ronda 9): el tema cristiano/gospel NO se agrega aquí a propósito —
        // a diferencia de década/idioma, esa condición SÍ se puede comprobar sobre el resultado ya
        // resuelto de la propia IA (ver el gate en [resolveBounded]), así que un resultado temprano de
        // la IA ya viene filtrado y no hace falta preferir la búsqueda por esa razón.
        val parsedForRace = MusicRequestQuery.build(prompt)
        // Ronda 11 (dueño: "nunca me pone exactamente lo que pido"): una canción que él NOMBRÓ y la
        // búsqueda encontró tal cual también es comprobable — la IA propone títulos que habría que
        // volver a buscar, y no garantiza que el primero sea esa canción.
        // Ronda 12: igual con un artista que el buscador CONFIRMÓ ("hip hop de eminem"): la IA ve la frase
        // sin ese candado y puede proponer canciones de otros.
        val verifiable = parsedForRace.decade != null || parsedForRace.language != null ||
            searchOutcome?.pinnedSpecific == true || searchOutcome?.artistLocked == true
        if ((verifiable || searchFirst) && search.isNotEmpty()) {
            aiJob?.cancel()
            return@coroutineScope Produced(
                name = prompt.trim().take(MAX_NAME_LENGTH),
                songs = search,
                fromAi = false,
                lockedArtist = lock?.name,
                lockedArtistId = lock?.id,
                pinned = searchOutcome?.pinnedSpecific == true,
                named = searchOutcome?.named == true,
            )
        }

        // Desempate a favor de la IA: solo si YA terminó. Esperarla aquí sería volver a la fila.
        val aiEarly = lockedAi(if (aiJob != null && aiJob.isCompleted) runCatching { aiJob.await() }.getOrNull() else null)
        if (aiEarly != null && aiEarly.songs.isNotEmpty()) {
            return@coroutineScope aiEarly
        }
        if (search.isNotEmpty()) {
            aiJob?.cancel()
            return@coroutineScope Produced(
                name = prompt.trim().take(MAX_NAME_LENGTH),
                songs = search,
                fromAi = false,
                lockedArtist = lock?.name,
                lockedArtistId = lock?.id,
                pinned = searchOutcome?.pinnedSpecific == true,
                named = searchOutcome?.named == true,
            )
        }
        // La búsqueda no dio nada: ahora sí merece la pena esperar a la IA hasta su correa.
        val aiLate = lockedAi(if (aiJob != null) {
            runCatching { aiJob.await() }.getOrNull()
        } else {
            runCatching {
                withTimeoutOrNull(MUSIC_REQUEST_AI_LEASH_MS) {
                    aiFlow(database, prompt, target, lock?.name, provider, apiKey, baseUrl, model, onResolveProgress)
                }
            }.getOrNull()
        })
        if (aiLate != null && aiLate.songs.isNotEmpty()) aiLate else null
    }

    /**
     * La cadena en sí: IA primero, búsqueda si la IA no está o no sirvió. Compartida por [generate] y
     * [produce] a propósito — dos copias de esta escalera acabarían divergiendo en el peldaño que
     * menos se prueba, que es justo el de la caída.
     */
    private suspend fun produceInternal(
        database: MusicDatabase,
        prompt: String,
        target: Int,
        soloArtist: String?,
        provider: String,
        apiKey: String,
        baseUrl: String,
        model: String,
        onResolveProgress: (done: Int, total: Int) -> Unit,
    ): Produced? {
        // UNA ventana de presupuesto para TODA la fase de IA (pedir + resolver + rellenar), directiva
        // del dueño 2026-08-31 ("las respuestas de IA son MUY lentas"). El código viejo abría una
        // ventana FRESCA por fase, así que pedir + rellenar podían sumar ~120 s mientras su propio
        // comentario decía "el MISMO presupuesto de 60 s" — el comentario era un placebo.
        val ai = withTimeoutOrNull(AI_BUDGET_MS) {
            aiFlow(database, prompt, target, soloArtist, provider, apiKey, baseUrl, model, onResolveProgress)
        }
        if (ai != null) return ai

        // RED DE SEGURIDAD SIN IA (directiva 2026-08-29: "la IA nunca puede terminar en un error").
        // Se llega aquí cuando el presupuesto expiró, la cadena de IA no está disponible (Worker
        // limitado, sin clave del usuario) o sus temas no resolvieron. Canciones REALES de la búsqueda
        // de YouTube Music para su descripción — el mismo enfoque sin LLM que usan InnerTune,
        // OuterTune y Metrolist para sus playlists automáticas.
        val fallback = withTimeoutOrNull(AI_BUDGET_MS) {
            searchFallbackPlaylist(prompt, soloArtist, target)
        }?.songs
        if (fallback.isNullOrEmpty()) return null
        return Produced(
            name = prompt.trim().take(MAX_NAME_LENGTH),
            songs = fallback,
            fromAi = false,
        )
    }

    /**
     * Requests about the LISTENER ([MusicRequestPersonal]) are answered from the phone's own play history, before the AI is asked
     * (key or no key). The history never leaves the phone; «algo diferente» only searches YouTube Music for ONE of the most played
     * artists by name, as opening that artist's radio does (the same one in every pass of a request: [discoverSeed]). Null = not such a request, or no history yet: the usual ladder answers.
     *  · «lo que más escucho» — the most played songs, most played first; what was served a moment ago is left out, so the
     *    background top-up and a repeated request go on down the list.
     *  · «algo diferente» — music next to what is played most («parecido a» one of the most played artists); the caller keeps
     *    of it only what was never played, by artists the taste profile does not know ([MusicRequestFocus.Discover]).
     */
    private suspend fun personalFromHistory(
        database: MusicDatabase,
        prompt: String,
        count: Int,
        taste: iad1tya.echo.music.reco.TasteProfile?,
        context: android.content.Context?,
        intent: MusicRequestIntent.Intent,
        discoverSeed: String?,
    ): Produced? {
        var drawn: String? = null
        val songs = when (MusicRequestPersonal.parse(prompt)) {
            MusicRequestPersonal.Kind.MOST_PLAYED -> {
                val top = runCatching { database.mostPlayedSongs(0L, limit = POOL_TARGET + count).first() }.getOrNull().orEmpty()
                    .let { played -> MusicRequestInstrumental.filter(prompt, played.map { it.toMediaMetadata() }) }
                top.filterNot { MusicRequestRecents.isRecent(it.id) }.ifEmpty { top }.take(count)
                    .also { served -> MusicRequestRecents.markServed(served.map { it.id }) }
            }
            MusicRequestPersonal.Kind.DISCOVER -> {
                val seed = discoverSeed ?: runCatching { database.mostPlayedArtists(0L).first() }.getOrNull().orEmpty()
                    .map { it.artist.name }.filter { it.isNotBlank() }.randomOrNull()
                    ?: return null
                drawn = seed
                val outcome = try {
                    withTimeoutOrNull(MUSIC_REQUEST_SEARCH_BUDGET_MS) {
                        searchFallbackPlaylist(prompt, null, count, taste, context, intent.copy(likeArtist = seed, cleanPrompt = ""))
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                outcome?.songs.orEmpty()
            }
            null -> return null
        }
        return songs.takeIf { it.isNotEmpty() }?.let {
            Produced(name = prompt.trim().take(MAX_NAME_LENGTH), songs = it, fromAi = false, discoverSeed = drawn)
        }
    }

    suspend fun generate(
        database: MusicDatabase,
        prompt: String,
        count: Int,
        provider: String,
        apiKey: String,
        baseUrl: String,
        model: String,
        onResolveProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): kotlin.Result<Result> {
        val target = count
        val soloArtist = AiPlaylistConstraints.extractSoloArtist(prompt)

        // La escalera (IA → búsqueda) vive en [produceInternal], compartida con [produce]. Lo que
        // queda aquí es lo propio de GUARDAR una playlist: la etiqueta honesta del origen y la
        // transacción.
        val produced = produceInternal(
            database, prompt, target, soloArtist, provider, apiKey, baseUrl, model, onResolveProgress,
        ) ?: return kotlin.Result.failure(EmptyResultException())

        // ETIQUETA PERSISTENTE DEL ORIGEN (directiva del dueño 2026-09-03: "cuando las crea no se basa
        // en lo que pido"): una playlist GUARDADA que no se parece a lo que pidió quedaba en la
        // biblioteca indistinguible de una curada, y eso es justo por lo que un resultado flojo se leía
        // como "la IA me ignoró". El prompt se recorta a MAX_NAME_LENGTH menos los 9 caracteres de la
        // etiqueta para que "(sin IA)" sobreviva SIEMPRE al corte (hallazgo #4 de la auditoría
        // adversarial: añadir primero y recortar después la borraba en los prompts largos, que es el
        // caso donde más probable es caer a la búsqueda).
        //
        // Esta etiqueta es de [generate] y NO de [produce] — ver el KDoc de [produce] para el por qué.
        val name = if (produced.fromAi) {
            produced.name
        } else {
            prompt.trim().ifBlank { prompt }.take(MAX_NAME_LENGTH - 9) + " (sin IA)"
        }
        val playlist = PlaylistEntity(
            id = PlaylistEntity.generateAuraPlaylistId(),
            name = name,
            bookmarkedAt = LocalDateTime.now(),
            isEditable = true,
            isLocal = true,
        )
        // Single transaction: create the playlist, persist songs, map them in order (atomic).
        database.transaction {
            insert(playlist)
            produced.songs.forEachIndexed { index, metadata ->
                insert(metadata)
                insert(
                    PlaylistSongMap(
                        playlistId = playlist.id,
                        songId = metadata.id,
                        position = index,
                    ),
                )
            }
        }
        return kotlin.Result.success(
            Result(
                playlistId = playlist.id,
                name = name,
                total = target,
                resolved = produced.songs.size,
                generatedWithoutAi = !produced.fromAi,
            ),
        )
    }

    /**
     * The AI-backed path, in the caller's [AI_BUDGET_MS] window: ask → parallel resolve →
     * conditional top-up. Returns null ONLY when nothing AI-usable survived; the caller then runs
     * the honest non-AI fallback.
     *
     * Devuelve [Produced] y **no guarda nada**: quién persiste (o no) es decisión del llamante —
     * [generate] crea la playlist, [produce] solo pone a sonar.
     */
    private suspend fun aiFlow(
        database: MusicDatabase,
        prompt: String,
        target: Int,
        soloArtist: String?,
        provider: String,
        apiKey: String,
        baseUrl: String,
        model: String,
        onResolveProgress: (done: Int, total: Int) -> Unit,
    ): Produced? {
        // Ask the AI (user key → Aura Worker). getOrNull() so a total
        // failure doesn't dead-end — the caller falls back to a non-AI playlist, not an error.
        // Thin pad (target + PAD_OVER_TARGET) instead of the old 1.5×: the row-198 anti-hallucination
        // prompt returns fewer but REAL tracks, so a big pad only bought extra output tokens
        // (≈ direct seconds on Llama 70B, the slowest leg) and made every answer slower for nothing.
        // The rare shortfall is the structured top-up's job, below.
        val requestCount = target + PAD_OVER_TARGET
        val flowStartedAt = System.currentTimeMillis()
        // Ask cap, BY PATH: the KEYLESS chain (the owner's path) gets the scaled [keylessAskCapMs]
        // — a hung Worker must fail fast into the instant non-AI fallback (2026-08-31: no dead
        // spinners), but the cap must still cover a legit 30-track ask or it would trade precision
        // for speed (see keylessAskCapMs). The USER KEY path keeps the full [AI_BUDGET_MS] window
        // for the ask: their provider may be deliberately slow, and "user key = full control"
        // (row 198 invariant) is not the place to harvest seconds.
        val askCapMs = if (apiKey.isBlank()) keylessAskCapMs(requestCount) else AI_BUDGET_MS
        val spec = withTimeoutOrNull(askCapMs) {
            AiPlaylistService.generate(prompt, requestCount, provider, apiKey, baseUrl, model)
                .onFailure {
                    timber.log.Timber.w(
                        "AI playlist: AI request failed (keyless=%b): %s",
                        apiKey.isBlank(),
                        iad1tya.echo.music.utils.privacySafeSummary(it),
                    )
                }
                .getOrNull()
        } ?: run {
            // Owner report 2026-09-14 ("dice que fue hecha sin IA"): the reason was never logged.
            timber.log.Timber.w("AI playlist: no AI answer within %d ms -> non-AI fallback", askCapMs)
            return null
        }

        // Auditoría del algoritmo (ronda 9): el resto del generador trata el tema cristiano/gospel
        // como rechazo duro cuando se pide explícitamente (MusicRequestMoods.requiresChristianContent),
        // pero esta ruta (con IA) nunca lo comprobaba — solo se lo pedía al modelo en el prompt, sin
        // verificar después. Ver el gate en [resolveBounded].
        // Owner 2026-12-17: «salsa no cristiana» names the faith only to rule it out.
        val requireChristian = MusicRequestMoods.requiresChristianContent(prompt) && !MusicRequestIntent.parse(prompt).secular
        val proposed = filterTracksForSoloArtist(spec.tracks, soloArtist)
        val firstPass = resolveBounded(database, proposed, soloArtist, target, requireChristian, onResolveProgress)
        var ordered = firstPass.distinctBy { it.id }.take(target)

        // Top-up ONLY when the first pass fell short of the target. With the thin pad and the
        // row-198 prompt the first pass reaches the target on most requests, so this second Worker
        // hop (10-17s + its own resolve) is now the exception, not the rule. It still runs INSIDE
        // the same budget window (the caller's single withTimeoutOrNull), never a second 60s.
        // The exclusions travel as a structured list (AiPlaylistPrompt), NOT concatenated into the
        // prompt: a literal "solo X. NO incluyas…: A, B, C" is not re-parseable by
        // extractSoloArtist, so the solo lock silently died on this round (owner wants EXACTNESS).
        val timeLeftMs = AI_BUDGET_MS - (System.currentTimeMillis() - flowStartedAt) - RESOLVE_RESERVE_MS
        if (ordered.size < target && timeLeftMs >= MIN_TOP_UP_MS) {
            val missing = target - ordered.size
            val exclude = ordered.map { it.title }
            // Same thin pad on the refill round: only what's missing plus the same cushion.
            val extra = withTimeoutOrNull(minOf(askCapMs, timeLeftMs)) {
                AiPlaylistService.generate(
                    prompt = prompt,
                    count = missing + PAD_OVER_TARGET,
                    provider = provider,
                    apiKey = apiKey,
                    baseUrl = baseUrl,
                    model = model,
                    excludeTitles = exclude,
                ).getOrNull()
            }
            if (extra != null) {
                val extraTracks = filterTracksForSoloArtist(extra.tracks, soloArtist)
                // Progress offset: the second wave's callback counts only ITS OWN results; add the
                // first pass's distinct count so the UI counter never runs BACKWARDS mid-refill.
                val baseCount = ordered.distinctBy { it.id }.size
                val secondPass = resolveBounded(
                    database = database,
                    proposed = extraTracks,
                    soloArtist = soloArtist,
                    target = missing,
                    requireChristian = requireChristian,
                    onResolveProgress = { done, _ ->
                        onResolveProgress((baseCount + done).coerceAtMost(target), target)
                    },
                )
                ordered = (firstPass + secondPass).distinctBy { it.id }.take(target)
            }
        }

        if (ordered.isEmpty()) {
            timber.log.Timber.w("AI playlist: %d AI tracks, none found in the catalogue -> non-AI fallback", proposed.size)
            return null
        }

        // The AI proposes a short name; fall back to the user's prompt (also used for the non-AI
        // playlist) when the model omitted or blanked it.
        val name = spec.name.ifBlank { prompt }.trim().ifBlank { prompt }.take(MAX_NAME_LENGTH)
        return Produced(name = name, songs = ordered, fromAi = true)
    }

    /**
     * Bounded-concurrency resolve of the AI proposals. The old loop was strictly serial — 12 tracks
     * ≈ 12 sequential YouTube searches ≈ 12s of spinner AFTER the AI reply, the second-slowest leg of
     * the chain. With [RESOLVE_CONCURRENCY] lanes the same work lands in ~¼ of the wall time while
     * the modem burst stays small (battery/heat rule).
     *
     * ORDER IS PRESERVED: results are collected by proposal index, so the playlist keeps the AI's
     * ordering. Parallelism never changes WHICH songs resolve — [SongResolver.resolve] is a pure
     * per-track lookup (local match first, then search), independent of the other tracks.
     *
     * Cancellation semantics are deliberately HONEST: no catch here. If the shared budget window
     * dies mid-wave, the wave is cancelled, `withTimeoutOrNull` in the caller yields null, and the
     * instant non-AI fallback runs — exactly what that fallback exists for. (Swallowing the
     * cancellation to "save a partial list" would mean persisting inside a cancelled scope, which
     * requires NonCancellable surgery for no real gain: the fallback already answers instantly.)
     */
    private suspend fun resolveBounded(
        database: MusicDatabase,
        proposed: List<TrackQuery>,
        soloArtist: String?,
        target: Int,
        // Auditoría del algoritmo (ronda 9): la ruta de IA (aiFlow) no aplicaba NINGUNO de los
        // rechazos duros que sí aplica la ruta de búsqueda (searchFallbackPlaylist) — ni tema
        // cristiano, ni idioma. Un LLM puede "olvidar" una instrucción del prompt igual que el
        // buscador puede devolver ruido; el prompt a la IA (AiPlaylistPrompt) le PIDE que respete
        // tema/idioma, pero pedir no es comprobar. requireChristian sí se puede comprobar de verdad
        // sobre el título/artista YA RESUELTO (real, del catálogo) — mismo mecanismo que
        // [searchFallbackPlaylist]'s christianOnly, aplicado aquí en el gate de aceptación para que
        // el top-up de abajo compense naturalmente lo que se rechace, igual que ya hace con el
        // artista. El idioma NO se agrega aquí: no hay una señal fiable de idioma por canción (a
        // diferencia del tema, que SÍ tiene palabras reconocibles en título/artista) — inventar un
        // detector de idioma sería la misma improvisación que esto existe para evitar.
        requireChristian: Boolean,
        onResolveProgress: (done: Int, total: Int) -> Unit,
    ): List<MediaMetadata> = resolveBoundedOrdered(
        proposed = proposed,
        resolveArtistFor = { track -> soloArtist?.takeIf { it.isNotBlank() } ?: track.artist },
        resolveOne = { title, artist -> SongResolver.resolve(database, title, artist) },
        accept = { mm ->
            acceptsResolvedSoloPrimary(mm, soloArtist) && (!requireChristian || looksChristianResolved(mm))
        },
        target = target,
        concurrency = RESOLVE_CONCURRENCY,
        onResolveProgress = onResolveProgress,
    )

    /** Igual que [MusicRequestMoods.looksChristian] pero sobre un [MediaMetadata] ya resuelto. */
    private fun looksChristianResolved(mm: MediaMetadata): Boolean =
        MusicRequestMoods.looksChristian(mm.title) || mm.artists.any { MusicRequestMoods.looksChristianArtist(it.name) }

    /**
     * Pure orchestration core of [resolveBounded], with every effect injected (the project's
     * [SongResolver.resolveOrdered] seam pattern) so the PARALLEL-RESOLVE CONTRACT is unit-tested
     * (AiPlaylistResolveBoundedTest) instead of trusting "it compiles":
     *  - order follows the AI's proposal order regardless of completion order;
     *  - concurrency is bounded ([concurrency] lanes — battery/heat rule);
     *  - soft short-circuit: once [target] results are accepted, waiting lanes skip their network hit
     *    (the old serial loop's early break, preserved);
     *  - the progress callback fires per completion, monotonically capped at [target].
     *
     * No cancellation swallowing: if the surrounding budget window dies, the wave is cancelled and
     * the caller's withTimeoutOrNull yields null → honest non-AI fallback.
     */
    internal suspend fun resolveBoundedOrdered(
        proposed: List<TrackQuery>,
        resolveArtistFor: (TrackQuery) -> String,
        resolveOne: suspend (title: String, artist: String) -> MediaMetadata?,
        accept: (MediaMetadata) -> Boolean,
        target: Int,
        concurrency: Int = RESOLVE_CONCURRENCY,
        onResolveProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<MediaMetadata> {
        if (proposed.isEmpty() || target <= 0) return emptyList()
        val semaphore = Semaphore(concurrency.coerceAtLeast(1))
        val byIndex = ConcurrentHashMap<Int, MediaMetadata>()
        // Distinct RESOLVED ids (not accepted entries): two different proposals can resolve to the
        // same video — the old serial loop counted distinct ids, and so does the short-circuit.
        val seenIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        coroutineScope {
            proposed.forEachIndexed { index, track ->
                launch {
                    semaphore.withPermit {
                        // Soft short-circuit (checked under the permit): enough DISTINCT results are
                        // in → this lane skips its network hit. Checked AFTER acquiring so a wave
                        // that already reached target does zero extra searches.
                        if (seenIds.size >= target) return@withPermit
                        val resolveArtist = resolveArtistFor(track)
                        val resolved = resolveOne(track.title, resolveArtist)
                        if (resolved != null && accept(resolved)) {
                            byIndex[index] = resolved
                            seenIds.add(resolved.id)
                        }
                        onResolveProgress(seenIds.size.coerceAtMost(target), target)
                    }
                }
            }
        }
        return proposed.indices.mapNotNull { byIndex[it] }
    }

    /**
     * The non-AI safety net behind the AI chain: REAL songs from YouTube Music search for the user's
     * description, so "AI playlists" never dead-end on "servicio ocupado" (owner directive
     * 2026-08-29). This is the no-LLM approach InnerTune/OuterTune/Metrolist use for auto playlists:
     * the search itself IS the recommender.
     *
     * La escalera, de más fiable a menos, y todo de-duplicado por id: **categoría oficial** de
     * YouTube Music ([MusicRequestMoods] — la categoría ES la prueba) → **listas de la búsqueda que
     * demuestran por título** que corresponden ([MusicRequestMatch], las dos mejores) → canciones
     * sueltas → vídeos, que solo se tocan si no hay nada. Cada peldaño no llena el cupo: llena un
     * MONTÓN ([POOL_TARGET]) del que al final se ELIGE ([MusicRequestRanking]) con el gusto del
     * usuario empujando sobre el orden de origen. Todo lo que sale es un [SongItem] real y reproducible
     * del mismo catálogo que ya suena en la app.
     */
    private suspend fun searchFallbackPlaylist(
        rawPrompt: String,
        soloArtist: String?,
        target: Int,
        taste: iad1tya.echo.music.reco.TasteProfile? = null,
        context: android.content.Context? = null,
        intent: MusicRequestIntent.Intent = MusicRequestIntent.parse(rawPrompt),
    ): SearchOutcome {
        // Fila 361: everything below works on the request WITHOUT its "sin X", count, year and "parecido a X"
        // parts ([MusicRequestIntent.cleanPrompt]) — "rock sin reggaeton" used to search "reggaeton".
        val prompt = intent.cleanPrompt
        // Fila 364 (dueño 2026-10-09: "pedí trap cristiano y dice que no encontró nada"): the whole search runs
        // under MUSIC_REQUEST_SEARCH_BUDGET_MS, and a timeout THREW AWAY everything already found. The network
        // steps now stop at their own deadline, so the check and the ranking below always get the pool they have.
        val searchDeadline = System.currentTimeMillis() + SEARCH_STEPS_BUDGET_MS
        fun inBudget(): Boolean = System.currentTimeMillis() < searchDeadline
        val parsed = MusicRequestQuery.build(prompt)
        // Dueño (2026-10-19): «algo parecido a Bad Bunny pero sin reguetón» se quedaba, tras quitar el «parecido a X» y la
        // negación, con la palabra «pero» y la buscaba como canción. Si NO queda nada que buscar y sí hay un artista de
        // referencia, la petición es solo la radio de ese artista (peldaño P): no se buscan textos sueltos.
        val onlyLike = parsed.query.isBlank() && intent.likeArtist != null
        val query = parsed.query.ifBlank { if (onlyLike) "" else prompt.trim().take(80) }
        if (query.isBlank() && !onlyLike) return SearchOutcome(emptyList(), pinnedSpecific = false)

        // UN MONTÓN Y LUEGO ELEGIR (dueño, 2026-09-17). Antes se aceptaban canciones por orden hasta
        // llenar el cupo, así que la primera fuente que pasara el filtro decidía el resultado entero.
        // Una sola página de lista ya trae cincuenta y pico, o sea que juntar candidatas NO cuesta ni
        // una llamada más — lo que cambia es que al final se puede elegir. Ver [MusicRequestRanking].
        val pool = ArrayList<SongItem>()
        val seen = HashSet<String>()
        // Ronda 12 (dueño: "hip hop de eminem" → solo la primera era de Eminem). El artista único puede
        // venir de la frase ([AiPlaylistConstraints.extractSoloArtist], "música de X") o confirmarse más
        // abajo con lo que devuelve el buscador ([MusicRequestArtist.confirm], "hip hop de X"). Todo lo
        // que filtra por artista lee ESTA variable, no el parámetro.
        var effectiveSolo: String? = soloArtist
        // Row 626 (owner 2026-11-01: «pido Luis Miguel y me pone de varios artistas que se llaman Luis Miguel; solo quiero al verdadero»): the
        // artist filter compared NAMES, and several channels share one. The real one is the first exact-name entry of YouTube's artist search
        // (the official artist ranks first); once known, a song credited to a same-named artist with ANOTHER channel id is turned away.
        var effectiveSoloId: String? = null
        suspend fun resolveSoloId(name: String?) {
            if (name.isNullOrBlank() || effectiveSoloId != null) return
            effectiveSoloId = YouTube.search(name, YouTube.SearchFilter.FILTER_ARTIST).getOrNull()
                ?.items?.filterIsInstance<com.music.innertube.models.ArtistItem>()
                ?.firstOrNull { MusicRequestArtist.sameName(it.title, name) }
                ?.id
        }
        // Row 2354: the song named with its singer («Sin Pijama de Becky G»): no word of it is a style, a mood or a refusal.
        val asked = rawPrompt.trim().take(80)
        var askedSearch: List<SongItem>? = null
        val refines = intent.excludedTerms.isNotEmpty() || intent.excludedStyles.isNotEmpty() || intent.likeArtist != null
        val named = if (MusicRequestNamed.lookups(rawPrompt).isNotEmpty() &&
            (refines || MusicRequestQuery.hasSubstance(MusicRequestQuery.residualBeyondCategory(rawPrompt)))
        ) {
            val found = YouTube.search(asked, YouTube.SearchFilter.FILTER_SONG).getOrNull()?.items?.filterIsInstance<SongItem>()
            askedSearch = found
            MusicRequestNamed.lookUp(rawPrompt, found.orEmpty())
        } else {
            null
        }
        if (named != null) effectiveSolo = null
        if (named == null && soloArtist != null) runCatching { resolveSoloId(soloArtist) }
        // Ronda 12 (dueño: "afro gospel"): palabras que califican al género y que la categoría o la lista
        // elegida tienen que nombrar también (ver [MusicRequestQuery.residualWords]).
        var qualifiers: List<String> = emptyList()
        // Ronda 10 (dueño: "cuando pida un nombre de artista con el nombre de la canción" debe
        // reproducir ESO específicamente cada vez, a diferencia de un pedido temático). Id de la
        // canción exacta que el peldaño -1 (bestSpecificMatch) confirma que el usuario nombró — si
        // existe, [MusicRequestRecents] nunca debe poder excluirla más abajo solo porque ya sonó en
        // un pedido anterior: es precisamente lo que está pidiendo otra vez.
        var specificMatchId: String? = null
        // Ronda 9 (dueño): pedir una canción o artista específico devolvía 20-25 copias/variantes de
        // LA MISMA canción — distintas subidas ("Official Video", "Lyrics", "Audio")— porque el
        // dedup solo miraba el id de YouTube, y cada subida tiene el suyo propio. Deduplicar TAMBIÉN
        // por título normalizado + artista principal hace que dos subidas de la misma canción cuenten
        // como una sola candidata, dejando sitio real para el resto de la cola.
        val seenTitles = HashSet<String>()
        // Row 2215 (owner 2026-12-23: «que meta lo mínimo posible» of AI music): YouTube is asked about each song as it is found, and
        // [dropAi] takes the marked ones out between the steps, so the next sources fill their place with songs made by people. An
        // artist he named is never judged, nor a request that asks for AI music.
        val aiWanted = context == null || iad1tya.echo.music.reco.AiMusic.asksForAi(prompt)
        val aiLeftOut = ArrayList<SongItem>()
        fun absorb(items: List<SongItem>) {
            val before = pool.size
            for (item in items) {
                if (pool.size >= POOL_TARGET) break
                val titleKey = dedupKey(item.title, item.artists.firstOrNull()?.name)
                if (seen.add(item.id) &&
                    seenTitles.add(titleKey) &&
                    soloPrimaryMatch(item.artists.map { it.name }, effectiveSolo) &&
                    soloIdMatch(item.artists.map { it.name to it.id }, effectiveSolo, effectiveSoloId)
                ) {
                    pool += item
                }
            }
            if (context != null && !aiWanted && effectiveSolo == null && pool.size > before) {
                iad1tya.echo.music.reco.AiMusic.prefetch(context, pool.drop(before).map { iad1tya.echo.music.reco.AiMusic.track(it) })
            }
        }
        suspend fun dropAi(waitMs: Long) {
            if (context == null || aiWanted || effectiveSolo != null || pool.isEmpty()) return
            val human = iad1tya.echo.music.reco.AiMusic.without(context, pool.toList(), "request", waitMs, spare = { it.id == specificMatchId }) {
                iad1tya.echo.music.reco.AiMusic.track(it)
            }
            if (human.size == pool.size) return
            val kept = human.mapTo(HashSet()) { it.id }
            aiLeftOut += pool.filter { it.id !in kept }
            pool.retainAll { it.id in kept }
        }
        // Past the steps' deadline a source is only worth its time when nothing at all was found: AI songs still beat an empty answer.
        fun nothingFound(): Boolean = pool.isEmpty() && aiLeftOut.isEmpty()
        var aiWaitLeft = AI_NOTES_STEPS_WAIT_MS
        suspend fun dropAiBetweenSteps() {
            val from = System.currentTimeMillis()
            dropAi(minOf(aiWaitLeft, searchDeadline - from).coerceAtLeast(0L))
            aiWaitLeft -= System.currentTimeMillis() - from
        }

        // Ronda 9 (dueño): "pedí reggae cristiano y me salió un artista que no es cristiano... si al
        // final va la palabra cristiano, tiene que respetar eso sí o sí". Las listas de los peldaños
        // 1-2 ya se verifican por TÍTULO DE LISTA ([MusicRequestMatch]/[MusicRequestMoods]) — la lista
        // entera es la prueba, así que filtrar cada canción suya otra vez por su propio título sería
        // incorrecto (una canción cristiana real casi nunca dice "cristiano" en su propio título).
        // Solo los peldaños 3-4 (canciones/vídeos sueltos del buscador) no pasan por ninguna
        // verificación hoy — ahí sí hace falta este filtro. Solo se activa si la petición lo
        // menciona: sin la palabra, sigue sin haber ningún filtro extra ("puede poner lo que
        // considere mejor").
        val requireChristian = !intent.secular && (MusicRequestMoods.requiresChristianContent(prompt) || intent.christian)
        // Fila 361: the words alone dropped most real Christian songs (Redimi2, Alex Campos say neither "Dios"
        // nor "Jesús" in their titles). An artist iTunes files as Christian & Gospel, or whose Last.fm tags say
        // worship/gospel, counts too. Snapshots read once, lazily (memory reads, no network).
        val christianGenres by lazy {
            context?.let { runCatching { iad1tya.echo.music.reco.GenreCache.snapshot(it) }.getOrNull() }.orEmpty()
        }
        val christianTags by lazy {
            context?.let { runCatching { iad1tya.echo.music.reco.ArtistTagStyles.snapshot(it) }.getOrNull() }.orEmpty()
        }
        // Fila 365: whether Last.fm tags the artist Christian ("christian rock", "ccm") — Petra's STYLE is rock.
        val christianFlags by lazy {
            context?.let { runCatching { iad1tya.echo.music.reco.ArtistTagStyles.christianSnapshot(it) }.getOrNull() }
                .orEmpty()
        }
        fun christianArtist(
            name: String,
            genres: Map<String, String> = christianGenres,
            tags: Map<String, String> = christianTags,
            flags: Map<String, Boolean> = christianFlags,
        ): Boolean {
            if (iad1tya.echo.music.reco.GenreLane.laneOfTrack(genres, name, null, null) ==
                iad1tya.echo.music.reco.GenreLane.CHRISTIAN
            ) {
                return true
            }
            val key = iad1tya.echo.music.reco.ArtistStyleMemory.key(name) ?: return false
            if (flags[key] == true) return true
            val tag = tags[key]
            return tag == iad1tya.echo.music.reco.MusicStyle.WORSHIP || tag == "gospel"
        }
        // Fila 365 (dueño 2026-10-09: "música de los 80 cristiana en inglés y dice que no encontró nada"). An artist
        // the app never looked up (nothing known about it yet) was DROPPED here before the check below could learn about
        // it — every first request for a new scene ended empty. Now such a song waits: it enters the pool marked
        // pending and stays only if, once its artist is looked up (MusicRequestStyleGate.learn), it IS Christian.
        val faithPending = HashSet<String>()
        fun christianOnly(items: List<SongItem>): List<SongItem> =
            if (!requireChristian) {
                items
            } else {
                items.filter { item ->
                    val sure = MusicRequestMoods.looksChristian(item.title) ||
                        item.artists.any { MusicRequestMoods.looksChristianArtist(it.name) || christianArtist(it.name) }
                    val unknown = !sure && item.artists.any { artist ->
                        iad1tya.echo.music.reco.ArtistStyleMemory.key(artist.name)?.let { it !in christianFlags } == true
                    }
                    if (unknown) faithPending += item.id
                    sure || unknown
                }
            }

        // Peldaño -1 — LO ESPECÍFICO GANA AL GÉNERO (ronda 9, dueño: "pedí death metal más el nombre
        // de una canción y de un artista, y reprodujo lo que quiso, no lo que pedí — quiero que
        // entienda cuando soy específico, con cualquier género"). Sin este paso, cuando la petición
        // también dispara [Parsed.preferPlaylists] (un género/momento reconocido), los peldaños 1-2
        // de abajo (categoría oficial / listas genéricas) llenaban el pool ANTES de que el peldaño 3
        // (búsqueda literal — el único que de verdad busca lo específico) llegara siquiera a correr,
        // así que lo concreto que pidió junto al género nunca aparecía. [residualBeyondCategory] es
        // lo que sobra de la petición tras quitar género/momento/década/idioma — si sobra algo
        // sustancial, es la canción/artista que mencionó, y se busca y antepone antes que nada.
        //
        // NO se exige soloArtist == null (ronda 9, siguiente reporte del dueño: seguía sin pasar
        // "cuando pido canciones en específico"). Nombrar un artista explícito ("de Queen") es
        // justamente la forma más común de ser específico, y [AiPlaylistConstraints.extractSoloArtist]
        // reconociéndolo NO debe apagar este peldaño — al revés, hacía que este mismo arreglo nunca
        // corriera para el caso que más lo necesita: género + artista + canción, los tres juntos.
        // residualBeyondCategory no quita nombres de artista, así que el residuo sigue teniendo la
        // canción/artista con la que bestSpecificMatch compara.
        //
        // Ronda 11 (dueño: "pido Redimi2 Flipando y me reproduce Blindao de Redimi2 ... y nunca me
        // pone exactamente lo que pido — ya lo he pedido más de 10 veces"). Tres huecos cerrados:
        //  · este peldaño solo corría con `preferPlaylists` (un género/momento en la frase). "redimi2
        //    flipando" no nombra ninguno, así que la canción exacta NUNCA se reconocía como pedida;
        //  · sin reconocerla, [MusicRequestRecents] la EXCLUÍA en cada pedido repetido (TTL 45 min) —
        //    justo lo que vivió al pedirla una y otra vez: salía cualquier otra de Redimi2;
        //  · aun reconocida, entraba al montón y [MusicRequestRanking] podía moverla (gusto, separación
        //    por artista). Ahora va FIJA en el primer puesto, fuera del ranking, y detrás su propia radio
        //    — "más como esto", que es lo que YouTube Music hace al tocar una canción.
        val residual = MusicRequestQuery.residualBeyondCategory(prompt)
        // Owner 2026-12-18: the live words are no part of an artist's name («música en vivo de David Meece» names David Meece).
        val artistResidual = MusicRequestQuery.residualBeyondCategory(MusicRequestLive.withoutLiveWords(prompt))
        var pinned: SongItem? = null
        // La misma búsqueda de canciones que el peldaño 3 haría con `query`: se reutiliza, no se repite.
        var songSearchCache: List<SongItem>? = null
        // Ronda 12: true cuando el resto de la petición resultó ser un ARTISTA (ver [MusicRequestArtist]).
        var artistLocked = false
        // Dueño (2026-10-19): «necesito que lo sepa interpretar… y que improvise». Una palabra que NO es un género de la
        // app, NO es una canción que el buscador devuelva y NO es un artista confirmado es, con casi toda seguridad, un
        // género o un tema que la app no conoce (una escena local, «música para pasear al perro»). Antes se quedaba en
        // la búsqueda de canciones sueltas; ahora también busca listas hechas por personas, y solo vale la que nombra
        // todas esas palabras en su título (como con cualquier otra palabra que califica).
        var themeRequest = false
        suspend fun pin(match: SongItem) {
            pinned = match
            specificMatchId = match.id
            // Marcada como vista para que ningún peldaño la vuelva a meter en el montón.
            seen.add(match.id)
            seenTitles.add(dedupKey(match.title, match.artists.firstOrNull()?.name))
            YouTube.next(WatchEndpoint(videoId = match.id, playlistId = "RDAMVM${match.id}"))
                .getOrNull()?.items
                ?.filter { it.id != match.id }
                ?.let { absorb(christianOnly(it)) }
        }
        if (named != null) {
            pin(named)
        } else if (residual.length >= 3 && MusicRequestQuery.hasSubstance(residual)) {
            // Con género/momento se busca la frase entera (como antes); sin ellos, la consulta limpia
            // de muletillas — "ponme" no ayuda al buscador a encontrar una canción.
            val specificQuery = if (parsed.preferPlaylists) prompt.trim().take(80) else query
            val candidates = (askedSearch?.takeIf { specificQuery == asked }
                ?: YouTube.search(specificQuery, YouTube.SearchFilter.FILTER_SONG).getOrNull()?.items?.filterIsInstance<SongItem>())
                ?.also { if (specificQuery == query) songSearchCache = it }
                .orEmpty()
            // Ronda 12 (dueño: "pedí hip hop de Eminem y solo la primera fue de Eminem; lo demás era de
            // otro cantante"). Antes de buscar una CANCIÓN con ese nombre, ¿el resto es un ARTISTA? Lo
            // decide el propio buscador: el resto tiene que ser exactamente el artista principal de
            // varias de las canciones que devolvió ([MusicRequestArtist.confirm]), o el artista único
            // que la frase ya nombró ("música de Eminem" deja "eminem" de resto, y fijar una canción con
            // "Eminem" en el título era el mismo fallo). Entonces no se fija nada: TODO lo que suena es
            // de ese artista (filtro de artista principal, el mismo de "solo X"), y las categorías
            // genéricas del género no se tocan — hip hop de cualquiera no es lo que pidió.
            val candidateArtists = candidates.map { it.artists.firstOrNull()?.name }
            // Owner 2026-12-21: «las mejores de J Balvin» — the name without the praise words before it.
            val artistName = MusicRequestQuery.nameResidual(artistResidual)
            val confirmedArtist = MusicRequestArtist.confirm(artistResidual, candidateArtists)
                ?: artistName.takeIf { it != artistResidual }?.let { MusicRequestArtist.confirm(it, candidateArtists) }
                // Dueño (2026-10-19): un artista cuyo nombre lleva una palabra de género («Pop Smoke», «Rock Hudson») deja
                // de resto solo «smoke»: se prueba también con la petición entera.
                ?: MusicRequestArtist.confirm(MusicRequestQuery.withoutLeadIn(prompt), candidateArtists)
                ?: MusicRequestArtist.confirm(MusicRequestQuery.withoutLeadIn(MusicRequestLive.withoutLiveWords(prompt)), candidateArtists)
                ?: soloArtist?.takeIf { MusicRequestArtist.sameName(it, artistResidual) || MusicRequestArtist.sameName(it, artistName) }
            val residualWords = MusicRequestQuery.residualWords(residual)
            val artistWords = MusicRequestQuery.residualWords(artistResidual)
            // Fila 503 (dueño 2026-10-29: «pedí lo mejor de Luis Miguel y me puso de Luis Miguel pero luego también de Cristian
            // Castro, nada que ver»): the artist lock above needs TWO songs of that artist in the first page of the search for
            // the WHOLE phrase («lo mejor de luis miguel»), and that page is full of compilations, tributes and covers by
            // other people. Unlocked, every later step (lists «Lo mejor de…», the radio of a pinned song, «más del mismo
            // artista») brings OTHER artists in. When the phrase search could not confirm it, the name is probed ALONE: the
            // search for just «luis miguel», and the artist's own entry — which counts only with a song of theirs there.
            suspend fun probe(name: String): String? {
                val alone = YouTube.search(name, YouTube.SearchFilter.FILTER_SONG).getOrNull()
                    ?.items?.filterIsInstance<SongItem>().orEmpty()
                val aloneArtists = alone.map { it.artists.firstOrNull()?.name }
                return MusicRequestArtist.confirm(name, aloneArtists)
                    ?: aloneArtists.firstOrNull { MusicRequestArtist.sameName(it, name) }?.let { songArtist ->
                        YouTube.search(name, YouTube.SearchFilter.FILTER_ARTIST).getOrNull()
                            ?.items?.filterIsInstance<com.music.innertube.models.ArtistItem>()
                            ?.firstOrNull { MusicRequestArtist.sameName(it.title, name) }
                            ?.let { songArtist }
                    }
            }
            val probedArtist = if (confirmedArtist == null && artistWords.isNotEmpty() && artistWords.size <= 4 &&
                artistResidual.length >= 4 && inBudget() &&
                !artistWords.all { MusicRequestRegion.isRegionWord(it) || iad1tya.echo.music.reco.MusicStyle.isSubStyleWord(it) }
            ) {
                // Owner 2026-12-21: then the name without the praise words before it («mas famosas romeo santos» → «romeo santos»).
                probe(artistResidual)
                    ?: artistName.takeIf { it != artistResidual && it.length >= 4 && inBudget() }?.let { probe(it) }
            } else {
                null
            }
            val lockedArtist = confirmedArtist ?: probedArtist
            // Fila 493 (dueño 2026-10-21: «cumbia villera cristiana argentina / colombiana / mexicana» daban lo mismo): un
            // país («colombiana») o el nombre de un subgénero («villera») describe el estilo, no nombra una canción ni un
            // artista. Antes se fijaba cualquier canción que se llamara exactamente así y las tres peticiones caían en la
            // misma lista genérica. Ahora son calificadores que el título de la lista tiene que demostrar.
            val qualifierOnly = residualWords.isNotEmpty() &&
                residualWords.all { MusicRequestRegion.isRegionWord(it) || iad1tya.echo.music.reco.MusicStyle.isSubStyleWord(it) }
            when {
                qualifierOnly -> {
                    qualifiers = residualWords
                    // «música de Chile» / «música argentina»: sin género ni momento, el país ES el tema; las listas que lo
                    // nombran en su título lo responden (antes se fijaba cualquier canción que se llamara «Argentina»).
                    if (!parsed.preferPlaylists && intent.styles.isEmpty()) themeRequest = true
                }
                lockedArtist != null -> {
                    artistLocked = true
                    if (effectiveSolo == null) effectiveSolo = lockedArtist
                    runCatching { resolveSoloId(effectiveSolo) }
                    // Lo que el buscador devolvió para la frase entera ("hip hop de eminem") va primero: es
                    // lo más cercano a lo que pidió dentro del catálogo de ese artista.
                    absorb(christianOnly(candidates))
                }
                // Ronda 12 (dueño: "afro gospel" → una canción con "Afro" en el título y luego gospel de
                // cualquiera). Una sola palabra junto a un género o momento casi nunca es una canción: es
                // lo que CALIFICA al género. Solo se fija si el título de una canción ES esa palabra
                // ("reggaeton gasolina" → "Gasolina"); si no, pasa a ser obligatoria para la categoría y
                // la lista (más abajo), en vez de fijar cualquier título que la contenga.
                parsed.preferPlaylists && residualWords.size == 1 -> {
                    val exact = exactTitleMatch(residual, candidates)
                    if (exact != null) {
                        pinned = exact
                    } else {
                        qualifiers = residualWords
                    }
                }
                else -> {
                    pinned = bestSpecificMatch(residual, candidates)
                        ?.takeIf { soloPrimaryMatch(it.artists.map { a -> a.name }, effectiveSolo) }
                    // Varias palabras junto a un género que no nombran ninguna canción ("salsa de puerto
                    // rico"): también califican al género.
                    if (pinned == null && parsed.preferPlaylists) {
                        qualifiers = residualWords
                    } else if (pinned == null && intent.styles.isEmpty() && residualWords.isNotEmpty()) {
                        themeRequest = true
                        qualifiers = residualWords
                    }
                }
            }
            pinned?.let { pin(it) }
        }
        // Otras versiones de la canción fijada (remix, en vivo, otra subida, a nombre de otro artista)
        // no pueden seguirla — salvo que él haya pedido justo una versión ("flipando remix").
        val pinnedBase = pinned?.let { baseTitleKey(it.title) }
        val wantsVersion = residual.split(Regex("[^\\p{L}\\p{N}]+")).any { it in VERSION_WORDS }

        // Peldaño S (fila 361) — LISTAS HECHAS POR PERSONAS QUE DEMUESTRAN EL ESTILO PEDIDO. "Merengue cristiano
        // 2026" busca listas con esas palabras y solo usa las que su TÍTULO prueba que son de ese estilo (y
        // cristianas, si se pidió); sus canciones cuentan como del estilo en la comprobación por canción. Va
        // antes que las categorías genéricas: es lo más exacto que hay para un estilo concreto.
        val styleVerified = HashSet<String>()
        // Fila 493: ids that came from a list whose TITLE proved the faith. Each song is checked too ([christianOnly]), but a
        // small Christian artist Last.fm never catalogued must not empty the result (the same relaxation as fila 364).
        val listFaith = HashSet<String>()
        // Row 2194: every song of the style lists used, to tell a singer of several musics from one of the style asked.
        val listSongs = ArrayList<SongItem>()
        fun absorbListSongs(songs: List<SongItem>) {
            val before = pool.size
            absorb(christianOnly(songs))
            if (requireChristian) for (idx in before until pool.size) listFaith.add(pool[idx].id)
        }
        // «… sin reggaetón»: a list whose own TITLE names an excluded style or word («Reggaeton Workout») is not a source. Only
        // the style the title names, never its family (rap and trap share one).
        fun namesExcluded(title: String): Boolean =
            iad1tya.echo.music.reco.MusicStyle.stylesIn(title).any { it in intent.excludedStyles } ||
                MusicRequestIntent.mentionsExcluded(intent, title)
        // [words]: the sub-style / country words every list title has to prove (fila 497 — before, only «cumbia cristiana»
        // was searched and proved, so «cumbia villera / colombiana / mexicana cristiana» all returned the same lists).
        // [moment]: «salsa para bailar» — the words any of which proves the moment in a list title; the search is then the
        // request as it was said, since «para bailar» is not a word of the style.
        suspend fun styleLists(words: List<String>, force: Boolean = false, moment: List<String> = emptyList()) {
            val groups = words.map { MusicRequestRegion.group(it) } + listOfNotNull(moment.takeIf { it.isNotEmpty() })
            for (style in intent.styles.take(2)) {
                if (pool.size >= POOL_TARGET || (!force && !inBudget())) break
                val q = (if (moment.isEmpty()) MusicRequestIntent.styleQuery(intent, style, words) else query.takeIf { it.isNotBlank() })
                    ?: continue
                val found = ArrayList<PlaylistItem>()
                YouTube.search(q, YouTube.SearchFilter.FILTER_FEATURED_PLAYLIST).getOrNull()
                    ?.items?.filterIsInstance<PlaylistItem>()?.take(PLAYLIST_CANDIDATES)?.let { found += it }
                YouTube.search(q, YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST).getOrNull()
                    ?.items?.filterIsInstance<PlaylistItem>()?.take(PLAYLIST_CANDIDATES)?.let { found += it }
                val year = intent.year?.toString()
                val leftovers = ArrayList<SongItem>()
                fun absorbVerified(songs: List<SongItem>) {
                    val before = pool.size
                    absorbListSongs(songs)
                    for (idx in before until pool.size) styleVerified.add(pool[idx].id)
                }
                found
                    .filter { MusicRequestIntent.playlistMatches(it.title, style, intent.christian, groups) && !namesExcluded(it.title) }
                    // Row 2194: a list that also names another music («Corridos con banda») only when there is none of the style alone.
                    .let { lists -> lists.filter { iad1tya.echo.music.reco.MusicStyle.namesOnly(it.title, intent.styles) }.ifEmpty { lists } }
                    .distinctBy { it.id }
                    .sortedByDescending { year != null && it.title.contains(year) }
                    .take(PLAYLISTS_USED + 1)
                    .forEach { pl ->
                        if (pool.size >= POOL_TARGET || (!nothingFound() && !inBudget())) return@forEach
                        YouTube.playlist(pl.id).getOrNull()?.songs?.let { songs ->
                            listSongs += songs
                            val order = songs.shuffled()
                            // Row 2194: a hundred songs of one Christian singer (no genre of theirs says a style) do not fill the request alone.
                            val share = if (requireChristian) POOL_TARGET / (PLAYLISTS_USED + 1) else order.size
                            absorbVerified(order.take(share))
                            leftovers += order.drop(share)
                            if (pool.size >= POOL_TARGET) dropAiBetweenSteps()
                        }
                    }
                if (leftovers.isNotEmpty()) dropAiBetweenSteps()
                absorbVerified(leftovers)
            }
        }
        val styleListsAllowed = intent.styles.isNotEmpty() && effectiveSolo == null && pinned == null
        if (styleListsAllowed) {
            // The exact request first; each step down gives up ONE thing and only when the lists found are too few: the
            // country, then the sub-style. The plain style is the last resort, after the rest of the ladder (below).
            // A moment named beside the style («salsa para bailar», «baladas románticas») leads: the lists that prove both
            // come first and the plain style completes them.
            val momentWords = MusicRequestMoods.momentWords(prompt)
            if (momentWords.isNotEmpty() && qualifiers.isEmpty()) styleLists(emptyList(), moment = momentWords)
            styleLists(qualifiers)
            val placeWords = qualifiers.filter { MusicRequestRegion.isRegionWord(it) }
            val subWords = qualifiers.filterNot { MusicRequestRegion.isRegionWord(it) }
            if (subWords.isNotEmpty() && placeWords.isNotEmpty()) {
                // Row 2215: only those still here; the AI ones that left prove nothing.
                fun verified(): Int = pool.count { it.id in styleVerified }
                dropAiBetweenSteps()
                if (verified() < target) styleLists(subWords)
                dropAiBetweenSteps()
                if (verified() < target) styleLists(placeWords)
            }
        }
        // Peldaño P (fila 361) — "PARECIDO A X": la radio de una canción de X, con X solo una o dos veces (pidió
        // algo como X, no a X).
        intent.likeArtist?.takeIf { named == null }?.let { like ->
            if (pool.size < POOL_TARGET && inBudget()) {
                val seedSong = YouTube.search(like, YouTube.SearchFilter.FILTER_SONG).getOrNull()?.items
                    ?.filterIsInstance<SongItem>()
                    ?.firstOrNull { song -> song.artists.any { MusicRequestArtist.sameName(it.name, like) } }
                if (seedSong != null) {
                    val radio = YouTube.next(WatchEndpoint(videoId = seedSong.id, playlistId = "RDAMVM${seedSong.id}"))
                        .getOrNull()?.items.orEmpty()
                    val byLike = radio.filter { song -> song.artists.any { MusicRequestArtist.sameName(it.name, like) } }
                    // Fila 503 (dueño 2026-10-29: «escuchar algo parecido a [el artista] no es exacto, la predicción falla»):
                    // the radio of ONE song drifts — it follows that song's mood, not the artist's public. What YouTube itself
                    // calls similar is the «Fans might also like» shelf of the ARTIST's page, so those artists lead the
                    // list (a few songs each, at most [SIMILAR_ARTISTS] pages), and the radio only completes it — keeping
                    // from the radio the songs of those same artists first.
                    val likeBrowseId = seedSong.artists.firstOrNull { MusicRequestArtist.sameName(it.name, like) }?.id
                        ?.takeIf { it.startsWith("UC") }
                    val similarArtists = if (likeBrowseId != null && inBudget()) {
                        YouTube.artist(likeBrowseId).getOrNull()?.sections
                            ?.firstOrNull { sec -> sec.items.isNotEmpty() && sec.items.all { it is com.music.innertube.models.ArtistItem } }
                            ?.items?.filterIsInstance<com.music.innertube.models.ArtistItem>()
                            ?.filter { it.id.startsWith("UC") && !MusicRequestArtist.sameName(it.title, like) }
                            ?.take(SIMILAR_ARTISTS).orEmpty()
                    } else {
                        emptyList()
                    }
                    val similarSongs = ArrayList<SongItem>()
                    for (artist in similarArtists) {
                        if (!inBudget()) break
                        YouTube.artist(artist.id).getOrNull()?.sections
                            ?.firstOrNull { sec -> sec.items.isNotEmpty() && sec.items.all { it is SongItem } }
                            ?.items?.filterIsInstance<SongItem>()?.take(SIMILAR_SONGS_PER_ARTIST)
                            ?.let { similarSongs.addAll(it) }
                    }
                    val similarNames = similarArtists.map { it.title }
                    val radioOfSimilar = radio.filter { song ->
                        song !in byLike && song.artists.any { a -> similarNames.any { MusicRequestArtist.sameName(a.name, it) } }
                    }
                    absorb(christianOnly(similarSongs))
                    absorb(christianOnly(radioOfSimilar))
                    absorb(christianOnly(radio.filterNot { it in byLike } + byLike.take(1)))
                }
            }
        }

        // Peldaño E (fila 435) — ÁLBUMES QUE YA ESTÁN EN LOS AÑOS PEDIDOS. La búsqueda de canciones sueltas no filtra por
        // año y las listas solo prueban la década por su título; aquí se buscan ÁLBUMES (la búsqueda de álbumes sí da el
        // año), se quedan los del rango y se traen sus canciones, que además llegan con año seguro.
        val eraRange = intent.eraRange.takeIf { named == null }
        if (eraRange != null && effectiveSolo == null && pinned == null && pool.size < POOL_TARGET && inBudget()) {
            val eraText = intent.styles.firstNotNullOfOrNull { MusicRequestIntent.styleQuery(intent, it, qualifiers) }
                ?: "$query ${eraRange.searchWord()}"
            absorb(christianOnly(MusicRequestEraYears.songsOfAlbumsIn(eraText, eraRange)))
        }

        // «Lo más nuevo» with neither an artist nor a style is «what is out now»: YouTube Music's own charts answer it, not a song
        // search of the phrase (it brought songs CALLED like that). The phrase is only searched if the charts give nothing.
        val newestOnly = intent.era == MusicRequestIntent.Era.NEW && !parsed.preferPlaylists && intent.styles.isEmpty() &&
            !requireChristian && eraRange == null && intent.likeArtist == null && effectiveSolo == null && pinned == null &&
            !MusicRequestQuery.hasSubstance(residual)
        if (newestOnly && inBudget()) absorb(trendingSongs())

        dropAiBetweenSteps()
        if ((parsed.preferPlaylists || intent.styles.isNotEmpty() || themeRequest) && named == null && effectiveSolo == null && inBudget()) {
            // Peldaño 0 — TENDENCIAS REALES (ronda 6, dueño: "lo que suena ahora"). Mismo espíritu que
            // el peldaño 1: no se le pide a la búsqueda ni a un LLM que ADIVINE qué está de moda —
            // se piden los charts reales de YouTube Music, que es la única fuente que de verdad lo
            // sabe. Si el usuario no pidió tendencias, esto no hace ninguna llamada de más.
            //
            // christianOnly aquí también (auditoría del algoritmo, ronda 9): el chart de tendencias
            // no tiene forma de saber si pediste tema cristiano — a diferencia de una lista curada
            // por título (peldaños 1-2), donde SÍ se confía en que el título es la prueba, un chart
            // general no demuestra nada sobre tema. Sin la palabra clave, sigue sin filtrar nada.
            if (parsed.trending && pool.size < POOL_TARGET) {
                absorb(christianOnly(trendingSongs()))
            }

            // Peldaño 1 — EL CATÁLOGO PROPIO DE YOUTUBE MUSIC. Sus categorías ("Años 80",
            // "Concentración") entregan listas editoriales suyas, y ahí la categoría ES la prueba para
            // década/género/momento — pickCategory ya exige que el título de la categoría los
            // demuestre. Pero el TEMA CRISTIANO no forma parte de esa prueba salvo que exista una
            // categoría dedicada ("Bachata Cristiana"): una categoría genérica que matcheó por
            // género/década (p. ej. "Bachata") no garantiza que cada canción suya sea cristiana, así
            // que christianOnly se aplica igual que en el resto de peldaños sin verificación de tema.
            moodCategoryPlaylists(prompt, parsed, qualifiers).filterNot { namesExcluded(it.title) }.take(PLAYLISTS_USED).forEach { pl ->
                if (pool.size < POOL_TARGET) {
                    YouTube.playlist(pl.id).getOrNull()?.songs?.let { absorb(christianOnly(it)) }
                }
            }

            // Peldaño 2 — listas de la búsqueda, y solo las que DEMUESTRAN por título que
            // corresponden ([MusicRequestMatch]). Ahora se usan las DOS mejores en vez de una: dos
            // curadores distintos dan más variedad que uno, y las dos han pasado la misma prueba.
            dropAiBetweenSteps()
            if (pool.size < POOL_TARGET && query.isNotBlank()) {
                val candidates = ArrayList<PlaylistItem>()
                YouTube.search(query, YouTube.SearchFilter.FILTER_FEATURED_PLAYLIST).getOrNull()
                    ?.items?.filterIsInstance<PlaylistItem>()?.take(PLAYLIST_CANDIDATES)
                    ?.let { candidates += it }
                YouTube.search(query, YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST).getOrNull()
                    ?.items?.filterIsInstance<PlaylistItem>()?.take(PLAYLIST_CANDIDATES)
                    ?.let { candidates += it }
                val conceptGroups = MusicRequestMoods.conceptGroupsFor(prompt, parsed, qualifiers)
                MusicRequestMatch.rankedIndices(candidates.map { it.title }, parsed, conceptGroups)
                    .filterNot { namesExcluded(candidates[it].title) }
                    .take(PLAYLISTS_USED)
                    .forEach { index ->
                        if (pool.size < POOL_TARGET) {
                            YouTube.playlist(candidates[index].id).getOrNull()?.songs?.let { absorbListSongs(it) }
                        }
                    }
            }
        }

        dropAiBetweenSteps()
        // Peldaño 3 — canciones sueltas del buscador (siempre, si todavía no hay nada).
        if (query.isNotBlank() && pool.size < POOL_TARGET && (inBudget() || nothingFound()) && !(newestOnly && pool.isNotEmpty())) {
            (songSearchCache ?: YouTube.search(query, YouTube.SearchFilter.FILTER_SONG).getOrNull()
                ?.items?.filterIsInstance<SongItem>())?.let { absorb(christianOnly(it)) }
        }
        // Peldaño 3b — EL CATÁLOGO DEL ARTISTA (ronda 12). Con el artista confirmado, una búsqueda por su
        // nombre trae el resto de sus canciones: más donde elegir y otra lista distinta si vuelve a pedir
        // lo mismo ([MusicRequestRecents]). Una sola petición más, y solo en este caso.
        if (artistLocked && pool.size < POOL_TARGET && inBudget()) {
            effectiveSolo?.let { artist ->
                YouTube.search(artist, YouTube.SearchFilter.FILTER_SONG).getOrNull()
                    ?.items?.filterIsInstance<SongItem>()?.let { absorb(christianOnly(it)) }
            }
        }
        // Peldaño 4 — los VÍDEOS son lo menos fiable (recopilaciones de una hora, versiones de
        // aficionado): en una petición de época o momento solo se tocan si no hay NADA.
        dropAiBetweenSteps()
        val videosAllowed = query.isNotBlank() &&
            (if (parsed.preferPlaylists || themeRequest) pool.isEmpty() else pool.size < target) &&
            (inBudget() || nothingFound()) && !(newestOnly && pool.isNotEmpty())
        if (videosAllowed) {
            YouTube.search(query, YouTube.SearchFilter.FILTER_VIDEO).getOrNull()
                ?.items?.filterIsInstance<SongItem>()?.let { absorb(christianOnly(it)) }
        }
        // Fila 493: pidió un subgénero o un país y nada de lo anterior lo encontró: el estilo a secas es mejor que nada.
        if (styleListsAllowed && qualifiers.isNotEmpty() && pool.size < MusicRequestStyleGate.MIN_RESULT &&
            (inBudget() || nothingFound())
        ) {
            styleLists(emptyList(), force = true)
        }
        // Solo «parecido a X» y la radio de X no trajo nada (no se encontró la canción de partida): se busca a X.
        if (onlyLike && pool.isEmpty()) {
            intent.likeArtist?.let { like ->
                YouTube.search(like, YouTube.SearchFilter.FILTER_SONG).getOrNull()
                    ?.items?.filterIsInstance<SongItem>()?.let { absorb(christianOnly(it)) }
            }
        }
        // Red de seguridad: si la consulta construida no dio nada, se prueba su petición TAL CUAL.
        if (pool.isEmpty() && (inBudget() || nothingFound()) && query != prompt.trim().take(80) && !onlyLike) {
            YouTube.search(prompt.trim().take(80), YouTube.SearchFilter.FILTER_SONG).getOrNull()
                ?.items?.filterIsInstance<SongItem>()?.let { absorb(christianOnly(it)) }
        }

        // Peldaño 5 — MÁS DEL MISMO ARTISTA (ronda 9, dueño: "si pido una canción o artista
        // específico, que la cola que sigue no sean 20-25 copias con el mismo nombre — que sea más
        // del mismo artista o género relacionado, para que se sienta inteligente"). Una búsqueda de
        // UNA canción/artista concretos no arrastra tantos resultados distintos como un género — el
        // pool queda corto — y lo poco que sí aparece es casi todo del MISMO artista: exactamente la
        // señal de que era eso lo que pidió. En vez de dejar que [MusicRequestRanking] rellene
        // REPITIENDO lo poco que hay, se completa con más canciones REALES de ese mismo artista.
        if (pool.size < target && inBudget()) {
            dominantArtist(pool)?.let { artist ->
                YouTube.search(artist, YouTube.SearchFilter.FILTER_SONG).getOrNull()
                    ?.items?.filterIsInstance<SongItem>()?.let { absorb(christianOnly(it)) }
            }
        }

        // Ronda 2, punto 1 del dueño: pedir el mismo prompt dos veces por separado no puede devolver la
        // MISMA lista — MusicRequestRanking.pick es determinístico a propósito dentro de una llamada
        // (eso es correcto), así que lo que cambia es el POOL que le llega: se excluye lo servido
        // recientemente por esta misma función antes de elegir. La canción específica del peldaño -1
        // ([specificMatchId]) NUNCA se excluye por esto — es literalmente lo que el usuario nombró,
        // y debe poder pedirla otra vez y recibirla otra vez (ronda 10, dueño: "cuando pida un nombre
        // de artista con el nombre de la canción" es la excepción a esta regla de variedad).
        var versionsDropped = 0
        if (pinnedBase != null && pinnedBase.isNotBlank() && !wantsVersion) {
            val before = pool.size
            pool.removeAll { baseTitleKey(it.title) == pinnedBase }
            versionsDropped = before - pool.size
        }
        // Solo contadores (regla 4 de AGENTS.md): prueba en el log si la canción nombrada quedó fija, si
        // el resto era un artista, y cuántas palabras calificaron al género (nunca cuáles).
        timber.log.Timber.i(
            "MUSIC_REQUEST specific=%b artist=%b theme=%b qualifiers=%d versionsDropped=%d pool=%d",
            pinned != null, artistLocked, themeRequest, qualifiers.size, versionsDropped, pool.size,
        )
        // Row 2140: the last answers are waited for inside the same GATE_WAIT_MS as the genres below: the search has no time to spare.
        val gateAt = System.nanoTime()
        // Only when no source brought a single song made by people. Before the checks below, which still hold for them.
        fun onlyAiWasFound() {
            if (pool.isNotEmpty() || pinned != null) return
            pool.addAll(aiLeftOut)
            aiLeftOut.clear()
        }
        onlyAiWasFound()
        // Row 1000: the ids kept only as filler (style or faith not confirmed); they go after the confirmed ones.
        val unconfirmed = HashSet<String>()
        suspend fun checkEachSong(waitMs: Long) {
            // Fila 361 — LA COMPROBACIÓN POR CANCIÓN ([MusicRequestStyleGate]): estilo, idioma, exclusiones y artista
            // real. Lo que él nombró (la canción fijada, el artista confirmado) nunca se juzga.
            if (context != null && pool.isNotEmpty()) {
                val protectedIds = buildSet {
                    specificMatchId?.let { add(it) }
                    if (named != null || artistLocked || soloArtist != null) pool.forEach { add(it.id) }
                }
                val knowledge = MusicRequestStyleGate.learn(
                    context,
                    // Fila 365: the artists whose faith is still unknown are looked up first (iTunes genre lookups are batched).
                    // Row 1000: ...the songs that play first before all others (MusicRequestRanking.lookupOrder).
                    MusicRequestRanking.lookupOrder(pool, pending = { it.id in faithPending }).mapNotNull { it.artists.firstOrNull()?.name },
                    if (intent.checkable) waitMs else waitMs / 2,
                )
                dropAi((GATE_WAIT_MS - (System.nanoTime() - gateAt) / 1_000_000L).coerceIn(0L, AI_NOTES_WAIT_MS))
                onlyAiWasFound()
                val outcome = MusicRequestStyleGate.judgeWithFallback(
                    intent,
                    pool.map { item ->
                        MusicRequestStyleGate.Cand(item.id, item.title, item.album?.name, item.artists.map { it.name })
                    },
                    styleVerified,
                    protectedIds,
                    knowledge,
                    target = target,
                    said = iad1tya.echo.music.reco.StyleContinuity.saidStyles(
                        listSongs.map { it.artists.firstOrNull()?.name to listOf(it.title, it.album?.name) }, intent.styles,
                    ),
                )
                MusicRequestStyleGate.log("search", intent, outcome)
                val keep = outcome.keptIds.toHashSet()
                pool.retainAll { it.id in keep }
                // Row 1000 (owner 2026-12-06: «me puso dembow, pero la que seguía era de otro género»): the confirmed songs first, the
                // unconfirmed filler after them — it used to keep its shuffled place among them.
                unconfirmed += pool.filter { it.id !in outcome.confirmedIds }.map { it.id }
                val confirmedFirst = pool.sortedBy { if (it.id in unconfirmed) 1 else 0 }
                pool.clear()
                pool.addAll(confirmedFirst)
            }
            // Fila 365: the songs whose artist was unknown when found stay only if that artist proved Christian now.
            if (faithPending.isNotEmpty()) {
                val genresNow = context?.let { runCatching { iad1tya.echo.music.reco.GenreCache.snapshot(it) }.getOrNull() }
                    .orEmpty()
                val tagsNow = context?.let { runCatching { iad1tya.echo.music.reco.ArtistTagStyles.snapshot(it) }.getOrNull() }
                    .orEmpty()
                val flagsNow = context
                    ?.let { runCatching { iad1tya.echo.music.reco.ArtistTagStyles.christianSnapshot(it) }.getOrNull() }
                    .orEmpty()
                val waiting = pool.count { it.id in faithPending }
                val unproven = pool.filter { item ->
                    item.id in faithPending && item.id != specificMatchId &&
                        item.artists.none { christianArtist(it.name, genresNow, tagsNow, flagsNow) }
                }
                // Fila 493: when almost nothing is CONFIRMED Christian, the songs of a list whose title said so stay (a small
                // Christian artist Last.fm does not know) rather than leaving the request empty.
                // Row 1000: ...unless what is known of the song's own artist (its iTunes genre) says it is not Christian; and they only fill.
                // Owner 2026-12-23 («boleros cristianos… solo me salga ese género»): with a style asked too, a short list of proven
                // Christian songs is better than filling it; the list's songs only come in when none is proven.
                val mercyBelow = if (intent.styles.isNotEmpty()) 1 else MusicRequestStyleGate.MIN_RESULT
                val mercy = if (pool.size - unproven.size < mercyBelow) {
                    unproven.filter { item ->
                        item.id in listFaith && item.artists.none { a ->
                            iad1tya.echo.music.reco.GenreLane.lookupGenre(genresNow, a.name)?.let { g ->
                                // «Praise & Worship», «CCM», «Inspirational» are Christian too (review D4).
                                !iad1tya.echo.music.reco.GenreLane.isChristianGenre(g) &&
                                    iad1tya.echo.music.reco.GenreLane.styleFamily(g) != iad1tya.echo.music.reco.GenreLane.STYLE_WORSHIP
                            } == true
                        }
                    }.map { it.id }.toSet()
                } else {
                    emptySet()
                }
                unconfirmed += mercy
                val unprovenIds = unproven.map { it.id }.toSet() - mercy
                pool.removeAll { it.id in unprovenIds }
                // Counts only (AGENTS.md rule 4).
                timber.log.Timber.i(
                    "MUSIC_REQUEST faith pending=%d confirmed=%d",
                    waiting,
                    pool.count { it.id in faithPending },
                )
            }
        }
        checkEachSong(GATE_WAIT_MS)
        // Row 2215: the few songs made by people were not what he asked for: the AI ones go through the same checks.
        if (pool.isEmpty() && aiLeftOut.isNotEmpty()) {
            onlyAiWasFound()
            // With years asked, their check needs the time that is left of [MUSIC_REQUEST_SEARCH_BUDGET_MS].
            checkEachSong(if (eraRange == null) GATE_WAIT_MS else 0L)
        }
        // Fila 435 — LA COMPROBACIÓN POR AÑO. Una canción de año seguro FUERA del rango pedido no suena nunca; las de año
        // desconocido solo rellenan cuando las seguras son pocas, y van detrás (ver [MusicRequestEra.select]).
        if (eraRange != null && pool.isNotEmpty()) {
            MusicRequestEraYears.prefetch(pool.mapNotNull { it.album?.id }, ERA_LOOKUP_BUDGET_MS)
            val selection = MusicRequestEra.select(
                items = pool.toList(),
                yearOf = { MusicRequestEraYears.yearOf(it) },
                range = eraRange,
                isProtected = { it.id == specificMatchId },
            )
            // Counts and years only (AGENTS.md rule 4): never a title, artist or id.
            timber.log.Timber.i(
                "MUSIC_REQUEST era=%d-%d in=%d unknown=%d out=%d kept=%d",
                eraRange.from, eraRange.to, selection.inRange, selection.unknown, selection.out, selection.kept.size,
            )
            pool.clear()
            pool.addAll(selection.kept)
        }
        // «Lo nuevo de X» / «lo más nuevo»: newest first. The album's year is the only date YouTube Music gives; a song whose
        // year is not known keeps its place behind the dated ones.
        val newestFirst = intent.era == MusicRequestIntent.Era.NEW && eraRange == null &&
            named == null && (newestOnly || artistLocked || soloArtist != null)
        if (newestFirst && pool.size > 1) {
            MusicRequestEraYears.prefetch(pool.mapNotNull { it.album?.id }, ERA_LOOKUP_BUDGET_MS)
            val byYear = pool.sortedByDescending { MusicRequestEraYears.yearOf(it) ?: 0 }
            pool.clear()
            pool.addAll(byYear)
        }
        // Row 2215: a song YouTube said nothing about yet goes after those it answered for (where the years do not set the order).
        if (!aiWanted && effectiveSolo == null && !newestFirst && eraRange == null) {
            val known = iad1tya.echo.music.reco.AiMusic.current()
            pool.sortBy { if (known.isAnswered(iad1tya.echo.music.reco.AiMusic.track(it))) 0 else 1 }
        }
        val fresh = pool.filter { it.id == specificMatchId || !MusicRequestRecents.isRecent(it.id) }
        // Ronda 10 (dueño: "sin importar cuántas veces lo pida, la lista debe ser diferente" para un
        // TEMA en palabras naturales — sueño, ejercicio, género, década). Antes, si excluir lo
        // reciente dejaba menos candidatas que target, se descartaba la exclusión ENTERA y volvía la
        // lista completa IDÉNTICA a la anterior — el "nunca vacío" de pick() se cumplía, pero a costa
        // de repetir exactamente lo que el dueño pidió que dejara de repetirse. Ahora se prefiere una
        // lista MÁS CORTA pero distinta sobre una completa pero idéntica; el pool original solo vuelve
        // como último recurso si de verdad no queda NADA fresco (p. ej. un pedido tan específico que
        // ya se sirvió todo su catálogo disponible dentro del TTL).
        val poolForRanking = if (fresh.isNotEmpty()) fresh else pool

        // Y ahora se elige: orden de origen como esqueleto, el gusto empuja unos puestos, lo marcado
        // con "No me gusta" se cae y no hay dos seguidas del mismo artista. Sin perfil ([taste] null)
        // el empujón es cero y esto devuelve exactamente el orden de origen.
        val head = pinned
        val picked = MusicRequestRanking.pick(
            candidates = poolForRanking,
            target = if (head != null) target - 1 else target,
            artistOf = { it.artists.firstOrNull()?.name },
            tasteOf = { item ->
                val names = item.artists.map { a -> a.name }
                val fit = taste?.let { it.scoreNames(names, item.title) - it.softPenalty(item.id, item.artists.map { a -> a.id }, names) } ?: 0.0
                // Newest first: the taste still drops a «No me gusta», it does not move the years around.
                if (newestFirst && fit > iad1tya.echo.music.reco.TasteProfile.AVOID / 2) 0.0 else fit
            },
            avoidScore = iad1tya.echo.music.reco.TasteProfile.AVOID,
            tierOf = { if (it.id in unconfirmed) 1 else 0 },
        )
        // Lo que nombró, primero y siempre — ni el gusto, ni "No me gusta", ni la variedad entre
        // pedidos pueden moverlo: es literalmente lo que pidió.
        val songs = listOfNotNull(head) + picked
        MusicRequestRecents.markServed(songs.map { it.id })
        return SearchOutcome(
            songs.map { it.toMediaMetadata() },
            pinnedSpecific = head != null,
            named = named != null,
            artistLocked = artistLocked,
            lockedArtist = effectiveSolo.takeIf { named == null && (artistLocked || soloArtist != null) },
            lockedArtistId = effectiveSoloId.takeIf { named == null && (artistLocked || soloArtist != null) },
        )
    }

    /**
     * Lo que da la búsqueda, si su primer puesto es la canción exacta que él nombró, y si todo es del
     * artista que su petición nombró (ronda 12).
     */
    private data class SearchOutcome(
        val songs: List<MediaMetadata>,
        val pinnedSpecific: Boolean,
        val named: Boolean = false,
        val artistLocked: Boolean = false,
        /** Row 651: the artist everything was filtered to, and their channel when it was resolved. */
        val lockedArtist: String? = null,
        val lockedArtistId: String? = null,
    )

    /**
     * Las listas editoriales de la categoría de YouTube Music que corresponde a su petición, o vacío
     * si ninguna corresponde claramente — y entonces la escalera sigue por la búsqueda, que es lo
     * honesto: usar una categoría que no es sería inventarse la respuesta.
     *
     * La taxonomía se cachea [MOODS_TTL_MS] porque cambia como mucho cada varios meses y pedirla en
     * cada petición sería una llamada de red a cambio de nada.
     */
    private suspend fun moodCategoryPlaylists(
        prompt: String,
        parsed: MusicRequestQuery.Parsed,
        qualifiers: List<String> = emptyList(),
    ): List<PlaylistItem> {
        val cached = cachedMoods
        val now = System.currentTimeMillis()
        val sections = if (cached != null && now - cachedMoodsAt < MOODS_TTL_MS) {
            cached
        } else {
            YouTube.moodAndGenres().getOrNull()?.also {
                cachedMoods = it
                cachedMoodsAt = now
            } ?: return emptyList()
        }
        val items = sections.flatMap { it.items }
        if (items.isEmpty()) return emptyList()
        val index = MusicRequestMoods.pickCategory(items.map { it.title }, prompt, parsed, qualifiers)
            ?: return emptyList()
        val endpoint = items[index].endpoint
        val browse = YouTube.browse(endpoint.browseId, endpoint.params).getOrNull() ?: return emptyList()
        return browse.items.flatMap { it.items }.filterIsInstance<PlaylistItem>()
    }

    /**
     * Las canciones de las secciones TRENDING/TOP de los charts reales de YouTube Music — ver
     * [MusicRequestQuery.Parsed.trending]. Vacío si la petición no pidió tendencias, si los charts no
     * responden, o si esa sección no trae canciones sueltas (a veces son álbumes/artistas).
     */
    private suspend fun trendingSongs(): List<SongItem> {
        val charts = YouTube.getChartsPage().getOrNull() ?: return emptyList()
        return charts.sections
            .filter { it.chartType == ChartsPage.ChartType.TRENDING || it.chartType == ChartsPage.ChartType.TOP }
            .flatMap { it.items }
            .filterIsInstance<SongItem>()
    }

    private fun filterTracksForSoloArtist(
        tracks: List<TrackQuery>,
        soloArtist: String?,
    ): List<TrackQuery> {
        if (soloArtist.isNullOrBlank()) return tracks
        return tracks.filter { AiPlaylistConstraints.artistAllowed(it.artist, soloArtist) }
    }

    /**
     * STRICTER solo-artist gate for the OWNER'S "no improvisation" directive: when the user asked for
     * ONE artist, only that artist's PRIMARY credits are accepted.
     *
     * The pre-existing gate (this same check without the position rule) already dropped resolved
     * songs whose credit list did not contain the requested artist at all. The gap left there: a
     * song where the artist appears only as a DEEP featured credit ("Jhayco, Bad Bunny" — Bad Bunny
     * last, a guest verse) satisfied `artists.any { … }` and entered a "solo Bad Bunny" playlist,
     * contradicting the primary-credit promise both prompt layers make.
     * [SongResolver.artistMatches] itself was already strict (normalized-name match with word
     * boundaries — verified, no `contains` gap there): the hole was the POSITION of the credit,
     * not the name comparison.
     *
     * Guest-position heuristic, honest about its limits: the requested artist must appear among the
     * FIRST [MAX_PRIMARY_CREDITS] credits of the resolved song. YouTube Music lists the primary
     * artist(s) first and features after; a primary credit is therefore near the front. An artist at
     * position 4+ of 5 is a featuring, and "solo X" must not resolve to someone else's song with a
     * X feature. Edge case kept true on purpose: when the credit list is SHORT (≤ [MAX_PRIMARY_CREDITS]
     * + 1 artists, the common collaboration shape "A & B"), any position still matches — dropping a
     * real "Bad Bunny & Jhayco" duet for ordering noise would sacrifice exactness the user can hear.
     */
    private fun acceptsResolvedSoloPrimary(mm: MediaMetadata, soloArtist: String?): Boolean =
        soloPrimaryMatch(mm.artists.map { it.name }, soloArtist)

    /** Credits searched for the primary artist before a credit is considered a "featuring" position. */
    private const val MAX_PRIMARY_CREDITS = 2

    /** Fila 503: «parecido a X» — how many of YouTube's similar artists are read, and how many songs of each. */
    private const val SIMILAR_ARTISTS = 4
    private const val SIMILAR_SONGS_PER_ARTIST = 5

    /**
     * Pure, unit-testable core of the strict solo-artist gate: true when [names] (the resolved song's
     * credit list, in order) carries [soloArtist] as a PRIMARY credit. No Android/network types.
     */
    /**
     * Row 626: with the channel id of the REAL artist known ([soloId]), a song whose credits name [soloArtist] only through a channel with
     * ANOTHER id is a namesake (another «Luis Miguel»): turned away. Credits with no id, or no soloId at all, cannot tell and pass.
     */
    internal fun soloIdMatch(credits: List<Pair<String, String?>>, soloArtist: String?, soloId: String?): Boolean {
        if (soloArtist.isNullOrBlank() || soloId.isNullOrBlank()) return true
        val named = credits.filter { SongResolver.artistMatches(it.first, soloArtist) }
        if (named.isEmpty()) return true
        return named.any { it.second == null || it.second == soloId }
    }

    internal fun soloPrimaryMatch(names: List<String>, soloArtist: String?): Boolean {
        if (soloArtist.isNullOrBlank()) return true
        val primary = names.take(MAX_PRIMARY_CREDITS)
        if (primary.any { SongResolver.artistMatches(it, soloArtist) }) return true
        // Short collaboration shape ("A & B"): the requested artist as the second named credit is
        // still a primary credit, not a guest feature.
        return names.size <= MAX_PRIMARY_CREDITS + 1 &&
            names.any { SongResolver.artistMatches(it, soloArtist) }
    }

    /**
     * Ronda 9 (dueño): pedir una canción o artista específico llenaba la cola con 20-25 copias de LA
     * MISMA canción — distintas subidas de YouTube ("Official Video", "Lyrics", "Audio Oficial"…)
     * cada una con su propio id, así que el dedup por id no las agarraba. Clave de dedup pura:
     * título normalizado (sin paréntesis/corchetes ni puntuación) + artista principal en minúsculas.
     */
    internal fun dedupKey(title: String, primaryArtist: String?): String {
        val normTitle = title.lowercase()
            .replace(Regex("""[(\[][^)\]]*[)\]]"""), " ")
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val normArtist = primaryArtist?.lowercase()?.trim().orEmpty()
        return "$normTitle|$normArtist"
    }

    /**
     * Ronda 9 (dueño): ver el peldaño 5 de [searchFallbackPlaylist]. El artista principal más común
     * en [items], o null si ninguno domina claramente (menos de la mitad) — sin dominancia clara no
     * hay señal fiable de que la petición fuera de un artista concreto, y no se inventa una.
     */
    internal fun dominantArtist(items: List<SongItem>): String? {
        if (items.isEmpty()) return null
        val counts = items.mapNotNull { it.artists.firstOrNull()?.name }
            .groupingBy { it }.eachCount()
        val leader = counts.entries.maxByOrNull { it.value } ?: return null
        return leader.key.takeIf { leader.value.toDouble() / items.size >= 0.5 }
    }

    /**
     * Ronda 9 (dueño): ver el peldaño -1 de [searchFallbackPlaylist]. El primer candidato cuyo
     * título + artista demuestra la MAYORÍA (≥60%, tolera una palabra de ruido suelta) de las
     * palabras de [residual] — lo que pidió más allá del género/momento/década — o null si ninguno
     * la demuestra lo bastante como para confiar en que es justo eso.
     */
    internal fun bestSpecificMatch(residual: String, candidates: List<SongItem>): SongItem? {
        // Auditoría del algoritmo (ronda 9, dueño: "vela que nada sea placebo"): antes se partía SOLO
        // por espacios y se comparaba por subcadena cruda (`hay.contains(it)`), así que "queen,
        // bohemian rhapsody" (la coma pegada al residuo) nunca calzaba palabra por palabra, y una
        // palabra corta del residuo podía matchear dentro de OTRA palabra del candidato sin ser la
        // misma (p. ej. "amor" dentro de "amoroso"). Partir por cualquier separador que no sea letra/
        // dígito limpia la puntuación, y comparar por límite de palabra (mismo patrón que ya usa
        // MusicRequestMoods.containsToken) evita el falso positivo por subcadena.
        val words = fold(residual).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }
        if (words.isEmpty()) return null
        // Ronda 11 (dueño: "pido Redimi2 Flipando y me reproduce Blindao de Redimi2... luego un remix").
        // Dos reglas nuevas:
        //  · al menos una palabra tiene que estar en el TÍTULO. Sin eso, "redimi2 flipando" aceptaba
        //    cualquier canción de Redimi2 (el artista solo ya cubre la mitad de las palabras) — y con
        //    ello "canciones de Queen" fijaba una canción cualquiera de Queen como si la hubiera nombrado;
        //  · entre las que pasan gana la de más cobertura, y una versión (remix, en vivo, cover…) pierde
        //    frente a la original salvo que él pida esa versión. Empate → la que el buscador puso antes.
        val wantsVersion = words.any { it in VERSION_WORDS }
        // «Pon lo que más escucho» pinned any song whose title holds «que» and «más». A filler word alone in the title proves
        // nothing: the title needs one of the words that NAME something ([MusicRequestQuery.residualWords]), unless the song
        // proves every word asked («Algo Más» de La Quinta Estación).
        val naming = MusicRequestQuery.residualWords(fold(residual)).ifEmpty { words }
        var best: SongItem? = null
        var bestScore = Double.NEGATIVE_INFINITY
        candidates.forEachIndexed { index, candidate ->
            val title = fold(candidate.title)
            val artists = fold(candidate.artists.joinToString(" ") { it.name })
            val titleHits = words.count { hasWord(title, it) }
            if (titleHits == 0) return@forEachIndexed
            val hits = words.count { hasWord(title, it) || hasWord(artists, it) }
            if (hits < words.size && naming.none { hasWord(title, it) }) return@forEachIndexed
            val coverage = hits.toDouble() / words.size
            if (coverage < 0.6) return@forEachIndexed
            var score = coverage * 10.0 - index * 0.01
            if (!wantsVersion && isVersionTitle(candidate.title)) score -= 5.0
            if (score > bestScore) {
                bestScore = score
                best = candidate
            }
        }
        return best
    }

    /**
     * Ronda 12: la canción cuyo título ES exactamente [residual] (una sola palabra junto a un género:
     * "reggaeton gasolina" → "Gasolina"), o null. A diferencia de [bestSpecificMatch] no basta con que el
     * título la CONTENGA — "afro gospel" fijaba cualquier título con "Afro". La versión original gana a
     * un remix/en vivo salvo que él pidiera esa versión; empate → la que el buscador puso antes.
     */
    internal fun exactTitleMatch(residual: String, candidates: List<SongItem>): SongItem? {
        val wanted = fold(residual).trim()
        if (wanted.isEmpty()) return null
        val wantsVersion = wanted.split(Regex("[^\\p{L}\\p{N}]+")).any { it in VERSION_WORDS }
        val matches = candidates.filter { baseTitleKey(it.title) == wanted }
        if (wantsVersion) return matches.firstOrNull()
        return matches.firstOrNull { !isVersionTitle(it.title) } ?: matches.firstOrNull()
    }

    /**
     * Palabras que marcan una VERSIÓN de una canción y no la canción en sí. Ronda 11 (dueño): tras la
     * canción pedida sonaba "un remix que le hicieron a la canción".
     */
    internal val VERSION_WORDS = setOf(
        "remix", "rmx", "live", "vivo", "version", "acustico", "acoustic", "cover", "karaoke",
        "instrumental", "slowed", "reverb", "sped", "mashup", "bootleg", "edit", "8d", "remaster",
        "remasterizado", "remastered", "unplugged", "demo", "tiktok", "nightcore",
    )

    /** true cuando el título se presenta como versión de otra canción (remix, en vivo, cover…). */
    internal fun isVersionTitle(title: String): Boolean {
        val t = fold(title)
        return VERSION_WORDS.any { hasWord(t, it) }
    }

    /**
     * La canción "de base" de un título, sin versión ni créditos ni subida: "Flipando (Remix)",
     * "Flipando - En Vivo", "Flipando ft. X [Official Video]" → "flipando". A propósito SIN artista:
     * un remix suele salir a nombre de quien lo hizo, y sigue siendo la misma canción.
     */
    internal fun baseTitleKey(title: String): String {
        var t = fold(title)
            .replace(Regex("""[(\[][^)\]]*[)\]]"""), " ")
        // "Canción - Remix" / "Canción - En Vivo": lo que va tras el guion es la versión.
        t = t.substringBefore(" - ")
        // Solo marcas de crédito inequívocas: "con"/"with" también forman parte de títulos reales.
        t = t.replace(Regex("""\b(feat|ft|featuring)\b.*$"""), " ")
        val words = t.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }
        val base = words.filter { it !in VERSION_WORDS && it != "en" }.joinToString(" ").trim()
        // Un título hecho solo de esas palabras ("Vivo", "Live") ES la canción: no se vacía.
        return base.ifBlank { words.joinToString(" ").trim() }
    }

    private fun hasWord(folded: String, word: String): Boolean =
        Regex("(?<![\\p{L}\\p{N}])${Regex.escape(word)}(?![\\p{L}\\p{N}])").containsMatchIn(folded)

    private fun fold(value: String): String =
        java.text.Normalizer.normalize(value.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
}
