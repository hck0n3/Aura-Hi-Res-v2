package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.db.entities.PlaylistSongMap
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.playlistimport.AiPlaylistGenerator
import iad1tya.echo.music.playlistimport.MusicRequestFocus
import iad1tya.echo.music.playlistimport.MusicRequestFocusFilter
import iad1tya.echo.music.playlistimport.MusicRequestHistory
import iad1tya.echo.music.reco.AffinityEngine
import iad1tya.echo.music.reco.GenreCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.util.UUID
import javax.inject.Inject

/**
 * "Pedir música": una descripción en lenguaje natural → canciones que empiezan a sonar.
 *
 * 🔴 Petición del dueño (2026-09-17): *"hay una función que tiene YouTube Music que se llama pedir
 * música, ¿se puede agregar esto a mi app pero de manera gratuita y funcional?"*, y después la forma
 * exacta: *"un híbrido que lleve la IA y cuando no detecte que la IA está disponible lo haga de manera
 * gratuita sin IA, pero que no haga referencia si lo hizo o no lo hizo con IA; cuando dé la respuesta
 * […] que solo entregue el resultado"*.
 *
 * ## En qué se diferencia de [AiPlaylistViewModel], que se parece mucho
 * Aquel **guarda una playlist** en la biblioteca y por eso etiqueta el origen ("(sin IA)"): una lista
 * guardada que no se parece a lo pedido queda ahí indistinguible de una curada, y la etiqueta es lo que
 * convierte esa sorpresa en información. Este **no guarda nada**: suena y ya. Ahí la etiqueta no
 * informa de nada accionable — solo interrumpe con detalle de implementación a alguien que pidió
 * canciones. De ahí que este estado no tenga ningún campo sobre el origen: no es que se omita al
 * mostrarlo, es que **no llega hasta aquí**. El origen se registra en el log dentro de
 * [AiPlaylistGenerator.produce], que es donde sirve para diagnosticar sin molestar.
 */
@HiltViewModel
class MusicRequestViewModel
@Inject
constructor(
    private val database: MusicDatabase,
    private val dislikeStore: iad1tya.echo.music.dislike.DislikeStore,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    init {
        // Row 2225: «Pedir de nuevo» kept on the phone (loaded once, off the main thread).
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { MusicRequestHistory.attach(context) }
    }

    private val _state = MutableStateFlow<MusicRequestUiState>(MusicRequestUiState.Idle)
    val state: StateFlow<MusicRequestUiState> = _state.asStateFlow()

    /**
     * Canciones que se suman a la cola YA sonando, en segundo plano — ver [firstBatchCount].
     * `SharedFlow` (no `StateFlow`) porque esto es un evento de una sola vez ("añade esto ahora"), no
     * un estado que una recomposición tardía deba volver a aplicar.
     */
    private val _extend = MutableSharedFlow<ExtendQueue>(extraBufferCapacity = 1)
    val extend: SharedFlow<ExtendQueue> = _extend.asSharedFlow()

    private var job: Job? = null

    /** Lo que hace falta para pedir la segunda opción de la última petición (fila 436). */
    private class AlternateArgs(
        val contextId: String,
        val prompt: String,
        val provider: String,
        val apiKey: String,
        val baseUrl: String,
        val model: String,
        val focus: MusicRequestFocus,
        val taste: iad1tya.echo.music.reco.TasteProfile?,
        val isFamiliar: (MediaMetadata) -> Boolean,
        val isPlayed: (MediaMetadata) -> Boolean,
        val familiarity: (MediaMetadata) -> Double,
        val total: Int,
        val discoverSeed: String?,
        /** Owner 2026-12-22: the request is for ONE artist (the filter reads the songs; the artist's catalogue is the last source). */
        val oneArtist: Boolean = false,
    )

    private var alternateArgs: AlternateArgs? = null

    /** Owner 2026-12-22: the song that kept playing at the head of a request's queue when the filter changed (context id to song). */
    @Volatile private var keptAtHead: Pair<String, MediaMetadata>? = null

    /** The caller kept [song] playing at the head of the queue of [contextId]: the background fill never adds it again. */
    fun keptAtHead(contextId: String, song: MediaMetadata) {
        keptAtHead = contextId to song
    }
    private var alternateAttempts = 0

    /**
     * La última petición que sonó, para poder VERLA y GUARDARLA después (YouTube Music muestra la estación con
     * sus primeras canciones y la deja añadir a la biblioteca; dueño, 2026-10-18). `songs` crece cuando llega el
     * relleno en segundo plano; [LastMusicRequest.fillRunning] dice si todavía puede crecer.
     */
    private val _last = MutableStateFlow<LastMusicRequest?>(null)
    val last: StateFlow<LastMusicRequest?> = _last.asStateFlow()

    /**
     * Deja una canción FUERA de la lista que se va a guardar (dueño, 2026-10-18: que lo que muestra la tarjeta sea
     * interactuable). No toca la cola que ya suena: es la lista a guardar la que cambia.
     */
    fun removeFromLast(songId: String) {
        _last.update { current ->
            current?.takeIf { !it.saved }?.copy(songs = current.songs.filterNot { it.id == songId }) ?: current
        }
    }

    /**
     * Busca la segunda opción de la última petición (fila 436). Una sola vez por petición: si ya se pidió, no hace nada.
     * Es otra pasada completa de [AiPlaylistGenerator.produce] — la primera lista ya está marcada como servida
     * (MusicRequestRecents), así que esta sale distinta — y además se le quitan por id las canciones de la primera.
     */
    fun loadAlternate() {
        val args = alternateArgs ?: return
        val current = _last.value ?: return
        if (current.contextId != args.contextId) return
        // Row 512: an «Empty» answer is not final — swiping back to the card asks again, up to [MAX_ALTERNATE_ATTEMPTS] times.
        val retry = current.alternate == AlternateOption.Empty && alternateAttempts < MAX_ALTERNATE_ATTEMPTS
        if (current.alternate != AlternateOption.NotAsked && !retry) return
        if (current.alternate == AlternateOption.NotAsked) alternateAttempts = 0
        alternateAttempts++
        _last.update { it?.takeIf { l -> l.contextId == args.contextId }?.copy(alternate = AlternateOption.Loading) ?: it }
        viewModelScope.launch(Dispatchers.IO) {
            val wanted = minOf(args.total, ALTERNATE_COUNT)
            val goodEnough = minOf(wanted, ALTERNATE_GOOD_ENOUGH)
            var songs = emptyList<MediaMetadata>()
            // Pass 1 as always; pass 2 (only when the first gave too few, or failed) with the memory of what was served
            // released except for the visible first list, so a narrow request still has a pool.
            for (pass in 0 until 2) {
                val visibleIds = _last.value?.takeIf { it.contextId == args.contextId }?.songs?.mapTo(HashSet()) { it.id }.orEmpty()
                if (pass == 1) iad1tya.echo.music.playlistimport.MusicRequestRecents.releaseExcept(visibleIds)
                val produced = try {
                    AiPlaylistGenerator.produce(
                        database = database,
                        prompt = args.prompt,
                        count = MusicRequestFocusFilter.candidatesFor(args.focus, wanted),
                        context = context,
                        provider = args.provider,
                        apiKey = args.apiKey,
                        baseUrl = args.baseUrl,
                        model = args.model,
                        taste = args.taste,
                        lockedArtist = iad1tya.echo.music.playlistimport.RequestArtistTargets.get(args.contextId)?.name,
                        discoverSeed = args.discoverSeed,
                    )
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                val visible = _last.value?.takeIf { it.contextId == args.contextId }?.songs.orEmpty()
                val more = MusicRequestFocusFilter.distinctFrom(visible + songs, produced?.songs.orEmpty().filter { it.id !in visibleIds })
                    .let { MusicRequestFocusFilter.select(args.focus, it, args.isFamiliar, args.isPlayed, args.oneArtist, args.familiarity).songs }
                songs = (songs + more).distinctBy { it.id }.take(wanted)
                if (songs.size >= goodEnough) break
            }
            // Owner 2026-12-22 («que tenga la capacidad de darme las dos opciones siempre»): a narrow request (one artist, a small
            // style) gave the same songs again on both passes, all already in the first list, and the card said there was no other
            // option. Then the artist's own catalogue, or the radio of the first list's songs checked against the request, fills it.
            if (songs.size < goodEnough) {
                val visible = _last.value?.takeIf { it.contextId == args.contextId }?.songs.orEmpty()
                val lock = iad1tya.echo.music.playlistimport.RequestArtistTargets.get(args.contextId)
                val extra = runCatching {
                    AiPlaylistGenerator.alternateFallback(database, context, args.prompt, lock, visible.take(ALTERNATE_RADIO_SEEDS))
                }.getOrNull().orEmpty()
                val more = MusicRequestFocusFilter.distinctFrom(visible + songs, extra)
                    .let { MusicRequestFocusFilter.select(args.focus, it, args.isFamiliar, args.isPlayed, args.oneArtist, args.familiarity).songs }
                songs = (songs + more).distinctBy { it.id }.take(wanted)
            }
            timber.log.Timber.i("MUSIC_REQUEST alternate pass result=%d wanted=%d attempt=%d", songs.size, wanted, alternateAttempts)
            _last.update { l ->
                l?.takeIf { it.contextId == args.contextId }?.copy(
                    alternate = if (songs.size < MIN_ALTERNATE) AlternateOption.Empty else AlternateOption.Ready(songs),
                    reasons = if (!l.reasonsKnown) l.reasons else l.reasons + iad1tya.echo.music.playlistimport.MusicRequestReason.of(
                        songs, args.isPlayed, args.isFamiliar, args.oneArtist, knowsArtists = args.taste != null,
                    ),
                ) ?: l
            }
        }
    }

    /**
     * El contexto con el que suena la segunda opción: el mismo objetivo (estilos, idioma, años) que la petición, para
     * que la cola inteligente que la continúe lo conserve. Devuelve el id nuevo.
     */
    fun contextForAlternate(): String? {
        val current = _last.value ?: return null
        val altId = current.contextId + ":alt"
        iad1tya.echo.music.reco.RequestStyleTargets.get(current.contextId)?.let {
            iad1tya.echo.music.reco.RequestStyleTargets.put(altId, it)
        }
        iad1tya.echo.music.playlistimport.RequestArtistTargets.get(current.contextId)?.let {
            iad1tya.echo.music.playlistimport.RequestArtistTargets.put(altId, it)
        }
        return altId
    }

    /** Guarda la segunda opción como lista local (fila 436). */
    fun saveAlternateAsPlaylist() {
        val snapshot = _last.value ?: return
        val alt = snapshot.alternate as? AlternateOption.Ready ?: return
        if (alt.saved || alt.songs.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching {
                val playlist = PlaylistEntity(
                    id = PlaylistEntity.generateAuraPlaylistId(),
                    name = (snapshot.title.trim().ifBlank { "Pedir música" } + " · 2").take(MAX_SAVED_NAME),
                    bookmarkedAt = LocalDateTime.now(),
                    isEditable = true,
                    isLocal = true,
                )
                database.transaction {
                    insert(playlist)
                    alt.songs.forEachIndexed { index, metadata ->
                        insert(metadata)
                        insert(PlaylistSongMap(playlistId = playlist.id, songId = metadata.id, position = index))
                    }
                }
            }.isSuccess
            if (ok) {
                _last.update { l ->
                    l?.takeIf { it.contextId == snapshot.contextId }?.copy(alternate = alt.copy(saved = true)) ?: l
                }
            }
        }
    }

    /** Quita la tarjeta de resultado (no toca lo que suena ni lo que ya se guardó). */
    fun dismissLast() {
        _last.value = null
    }

    /**
     * Guarda la última petición como lista local con TODAS las canciones que se conocen ahora. Lo llama la hoja
     * solo cuando el relleno ya terminó, para no guardar un ocho de veinticinco.
     */
    fun saveLastAsPlaylist() {
        val snapshot = _last.value ?: return
        if (snapshot.saved || snapshot.songs.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching {
                val playlist = PlaylistEntity(
                    id = PlaylistEntity.generateAuraPlaylistId(),
                    name = snapshot.title.trim().ifBlank { "Pedir música" }.take(MAX_SAVED_NAME),
                    bookmarkedAt = LocalDateTime.now(),
                    isEditable = true,
                    isLocal = true,
                )
                database.transaction {
                    insert(playlist)
                    snapshot.songs.forEachIndexed { index, metadata ->
                        insert(metadata)
                        insert(PlaylistSongMap(playlistId = playlist.id, songId = metadata.id, position = index))
                    }
                }
            }.isSuccess
            if (ok) _last.update { current -> current?.takeIf { it.contextId == snapshot.contextId }?.copy(saved = true) ?: current }
        }
    }

    /**
     * Cuántas canciones esperar antes de arrancar a sonar.
     *
     * 🔴 Diez, por orden del dueño (2026-09-17): *"que el máximo de canciones que busque sean 10 para
     * que responda más rápido"*. Eran 25. Y el dueño pidió de vuelta el 2026-09-22: *"quiero que
     * siempre reproduzca de inmediato y en segundo plano agregue 25 canciones"* — es decir, ya no hace
     * falta elegir entre "rápido" y "25": arrancar con un lote más chico y completar el resto sin que
     * nadie espere consigue las dos cosas a la vez. [firstBatchCount] es ese primer lote (arranca en
     * segundos, igual que antes); [targetCount] es el total al que se completa en segundo plano.
     */
    private val firstBatchCount = 8

    /** Ver [firstBatchCount]. Vuelve a 25 (el valor de antes de 2026-09-17). */
    private val targetCount = 25

    /**
     * Cuántos eventos de escucha lee el perfil de gusto. Seiscientos son varias semanas de uso real y
     * una sola consulta; los 3000 del reproductor son para su perfil completo, que se cachea cinco
     * minutos y aquí no hace falta: esto solo tiene que ordenar sesenta candidatas.
     */
    private val TASTE_EVENTS = 600

    /** Ids de canciones ya reproducidas que lee «Descubrir» (solo ids; una consulta). */
    private val PLAYED_IDS_LIMIT = 5000

    /** Largo máximo del nombre de la lista que se guarda. */
    private val MAX_SAVED_NAME = 60

    /** Cuántas canciones trae la segunda opción (la primera suena con el lote de siempre y se completa aparte). */
    private val ALTERNATE_COUNT = 15

    /** Row 512: the second option is worth showing from this many songs; below it the card says there is no other option. */
    private val MIN_ALTERNATE = 3

    /** Row 512: a second pass (with the served-memory released) runs only while the list is shorter than this. */
    private val ALTERNATE_GOOD_ENOUGH = 10

    /** Row 512: how many times the card may ask again after an empty answer. */
    private val MAX_ALTERNATE_ATTEMPTS = 3

    /** Owner 2026-12-22: the first-list songs whose radio is the last source of the second option. */
    private val ALTERNATE_RADIO_SEEDS = 3

    /** Owner 2026-12-22: the artist of the song playing, for «más de este artista» ([MusicRequestRefine]); set by the screen. */
    @Volatile var playingArtist: String? = null

    fun request(
        typed: String,
        provider: String,
        apiKey: String,
        baseUrl: String,
        model: String,
        focus: MusicRequestFocus = MusicRequestFocus.All,
    ) {
        if (job?.isActive == true) return
        if (typed.isBlank()) return
        // Owner 2026-12-22: «si cambio el filtro, la lista tiene que volver a recargarse». The same request with another filter
        // keeps the song that is playing (the caller does not pause it, and the new list follows it).
        // Owner 2026-12-22 («ajustar la lista sin empezar de cero»): a follow-up under a result («más movida», «sin reggaetón») is
        // read with the request on screen, and adjusts that list as a filter change does: the song playing goes on.
        val previous = _last.value
        val said = typed.trim()
        val refined = iad1tya.echo.music.playlistimport.MusicRequestRefine.combine(
            previous?.typed, said, playingArtist, oneArtist = previous?.oneArtist == true,
        )
        val asked = refined?.prompt ?: said
        val replaces = previous?.takeIf { refined != null || (it.typed == asked && it.chip != focus) }?.contextId
        val chip = focus
        // Owner 2026-12-18: «q», «pa», «una hora», «este año» read as words and numbers by every reader below.
        val prompt = iad1tya.echo.music.playlistimport.MusicRequestWords.normalize(asked)
        job = viewModelScope.launch(Dispatchers.IO) {
            _state.value = MusicRequestUiState.Working(0, 0, replaces = replaces)
            // «Algo diferente / que no haya escuchado» IS the Discover filter and «lo que más escucho» is none, whatever the chip says.
            val personal = iad1tya.echo.music.playlistimport.MusicRequestPersonal.parse(prompt)
            val focus = when (personal) {
                iad1tya.echo.music.playlistimport.MusicRequestPersonal.Kind.DISCOVER -> MusicRequestFocus.Discover
                iad1tya.echo.music.playlistimport.MusicRequestPersonal.Kind.MOST_PLAYED -> MusicRequestFocus.All
                null -> focus
            }
            // 🔴 SU GUSTO, CONSTRUIDO EN PARALELO (dueño, 2026-09-17: *"haz lo mejor de esa
            // recomendación"*).
            //
            // La app ya sabe qué le gusta — es el mismo perfil que usan la radio, Inicio y el
            // aleatorio inteligente — y "pedir música" lo ignoraba por completo: le daba los 80 de
            // cualquiera en vez de LOS SUYOS. Se construye aquí con el mismo motor
            // ([AffinityEngine]), y **arrancado antes** de la petición para que sus lecturas de base
            // de datos corran mientras la red trabaja: el usuario no espera ni un milisegundo más.
            //
            // Solo eventos y "No me gusta": es una lectura, no las cinco que hace el reproductor para
            // su perfil completo. Con eso ya sabe de artistas y géneros, que es lo que hace falta para
            // ELEGIR entre sesenta candidatas. Si falla, null — y entonces no se personaliza nada, que
            // es exactamente como estaba.
            val tasteJob = async {
                runCatching {
                    val events = database.recentEventsWithSong(TASTE_EVENTS).first()
                    // Auditoría del algoritmo (ronda 9, dueño: "vela que nada sea placebo"): sin
                    // artistGenres, el bono de género de AffinityEngine (el más grande de los tres:
                    // 0.55, más que el de artista o el de carril) nunca se sumaba acá — el comentario
                    // de esta misma función prometía "artista y género" pero solo llegaba el primero.
                    // GenreCache.snapshot es una lectura en memoria (SharedPreferences ya cacheadas),
                    // no red — gratis en este presupuesto reducido.
                    // Row 2160: and what he corrected («Olvidar», «Fijar», «Menos de esto», quick skips, soft likes), as Inicio and the queue.
                    val disliked = dislikeStore.snapshot()
                    val marks = iad1tya.echo.music.reco.TasteInputs.marks(context, database, disliked)
                    AffinityEngine.buildProfile(
                        events, disliked, artistGenres = GenreCache.snapshot(context),
                        quickSkips = marks.quickSkips, dislikedSongs = marks.dislikedSongs, softLikes = marks.softLikes,
                        tasteEdits = marks.edits,
                    )
                }.getOrNull()
            }
            // «Conocido / Descubrir»: lo ya reproducido (solo ids, una consulta) y «¿le suena este artista?»
            // según el MISMO perfil de gusto. Owner 2026-12-22: also with «Todo», for the reason shown under each song
            // ([MusicRequestReason]); two local reads, beside the taste profile's (null: the read failed).
            val playedIdsJob = async {
                runCatching { database.recentPlayedSongIds(PLAYED_IDS_LIMIT).toHashSet() }.getOrNull()
            }
            // Y por título+artista: la misma canción llega con ids distintos (pista de álbum, vídeo oficial…). «Conocido» de UN artista
            // también lo lee (owner 2026-12-22: lo conocido de ese artista es lo que ya has escuchado de él).
            val playedKeysJob = async {
                runCatching {
                    database.recentPlayedTitleArtists(PLAYED_IDS_LIMIT)
                        .mapTo(HashSet()) { iad1tya.echo.music.playback.NoRepeatKey.of(it.title, it.artist) }
                }.getOrNull()
            }
            val taste = tasteJob.await()
            val playedRead = playedIdsJob.await()
            val keysRead = playedKeysJob.await()
            // A reason is said only from what could be read: without what was played, none ([MusicRequestReason]).
            val reasonsKnown = playedRead != null && keysRead != null
            val playedIds: Set<String> = playedRead.orEmpty()
            val playedKeys: Set<String> = keysRead.orEmpty()
            val isPlayed: (MediaMetadata) -> Boolean = { m ->
                m.id in playedIds || MusicRequestFocusFilter.songKey(m) in playedKeys
            }
            // Row 2160: for «Descubrir», an artist he played and then forgot in «Mi gusto» or keeps skipping is not new to him. Only one
            // he did play, so the reason under its songs stays true ([MusicRequestReason]).
            val playedArtists = playedKeys.mapTo(HashSet()) { it.substringAfterLast('|') }
            val forgotten = iad1tya.echo.music.reco.TasteInputs.forgottenNames(iad1tya.echo.music.reco.ArtistTasteEdits.read(context))
            val isFamiliar: (MediaMetadata) -> Boolean = { m ->
                taste != null && m.artists.any { a ->
                    MusicRequestFocusFilter.artistVariants(a.name).any {
                        taste.isKnownArtist(it) || (focus == MusicRequestFocus.Discover &&
                            iad1tya.echo.music.playback.NoRepeatKey.normalizeArtist(it) in playedArtists &&
                            (taste.hasHeardArtist(it) || iad1tya.echo.music.reco.ArtistTasteEdits.nameKey(it) in forgotten))
                    }
                }
            }
            val familiarity: (MediaMetadata) -> Double = { m ->
                taste?.let { it.scoreNames(m.artists.map { a -> a.name }, m.title) - it.softPenalty(m.id, m.artists.map { a -> a.id }, m.artists.map { a -> a.name }) } ?: 0.0
            }
            // Fila 361: "pon 50 canciones de salsa" — the count he asked for (5..100), else the usual 25.
            val intent = iad1tya.echo.music.playlistimport.MusicRequestIntent.parse(prompt)
            val requestedTotal = intent.count?.coerceIn(5, 100) ?: targetCount
            val produced = AiPlaylistGenerator.produce(
                database = database,
                prompt = prompt,
                count = MusicRequestFocusFilter.candidatesFor(focus, minOf(firstBatchCount, requestedTotal)),
                context = context,
                provider = provider,
                apiKey = apiKey,
                baseUrl = baseUrl,
                model = model,
                onResolveProgress = { done, total ->
                    _state.value = MusicRequestUiState.Working(done, total, replaces = replaces)
                },
                taste = taste,
            )
            if (produced == null || produced.songs.isEmpty()) {
                _state.value = MusicRequestUiState.Empty
                return@launch
            }
            // Con filtro se pidieron el doble de candidatos: se aplica y se deja el primer lote del tamaño de
            // siempre (nunca vacío: ver MusicRequestFocusFilter).
            // Owner 2026-12-22 («David meece» + «Descubrir» gave the same list: every song was of an artist he knows, so the filter let
            // all of them through as «relaxed»). With ONE artist the filter reads the songs ([MusicRequestFocusFilter.select]
            // oneArtist), and when the search brought too few that fit, the artist's own catalogue is asked for more.
            val oneArtist = produced.lockedArtist != null
            var pool = produced.songs
            var selected = MusicRequestFocusFilter.select(focus, pool, isFamiliar, isPlayed, oneArtist, familiarity)
            if (oneArtist && focus != MusicRequestFocus.All && (selected.relaxed || selected.songs.size < firstBatchCount)) {
                val more = AiPlaylistGenerator.lockedArtistSongs(
                    database, context, prompt, iad1tya.echo.music.playlistimport.RequestArtistTargets.Lock(produced.lockedArtist!!, produced.lockedArtistId),
                ).let { MusicRequestFocusFilter.distinctFrom(pool, it) }
                if (more.isNotEmpty()) {
                    pool = pool + more
                    selected = MusicRequestFocusFilter.select(focus, pool, isFamiliar, isPlayed, oneArtist, familiarity)
                }
            }
            // Row 2354: the song he named goes first, whatever the filter says of it.
            val namedSong = pool.firstOrNull().takeIf { produced.pinned }
            val firstSongs = (listOfNotNull(namedSong) + selected.songs.filter { it.id != namedSong?.id })
                .take(minOf(firstBatchCount, requestedTotal))
            // The artist's catalogue is not marked by the search: the next filter or the second option starts after these.
            if (oneArtist) iad1tya.echo.music.playlistimport.MusicRequestRecents.markServed(firstSongs.map { it.id })
            MusicRequestHistory.record(asked)
            // Row 2225: the covers of what plays, for its card in «Pedir de nuevo».
            MusicRequestHistory.recordCovers(asked, firstSongs.mapNotNull { it.thumbnailUrl })
            // Un id propio de ESTE pedido: la cola no lleva contextId todavía (nunca lo necesitó,
            // era una lista suelta), y ahora hace falta para que el relleno de abajo sepa que sigue
            // siendo la MISMA cola antes de sumarle canciones — si mientras tanto puso otra cosa a
            // sonar, el relleno no se mete ahí.
            val contextId = "MR:" + UUID.randomUUID()
            // Fila 361: the smart queue that continues this request keeps exactly what was asked.
            // Owner audit 2026-12-17: with ONE artist locked («música de Daft Punk», «el último disco de Bad Bunny») a style word is
            // part of a name; the artist lock (row 651) keeps the queue, a style read from the name would turn the artist's songs away.
            val queueStyles = if (produced.lockedArtist != null) emptySet() else intent.styles
            if (!produced.named && (queueStyles.isNotEmpty() || intent.language != null || intent.eraRange != null || intent.excludedStyles.isNotEmpty() || intent.secular)) {
                iad1tya.echo.music.reco.RequestStyleTargets.put(
                    contextId,
                    iad1tya.echo.music.reco.StyleContinuity.Target(
                        styles = queueStyles.ifEmpty { null },
                        language = intent.language,
                        christian = intent.christian,
                        // Row 435: the queue that continues the request keeps the YEARS too (it used to drift to any year).
                        era = intent.eraRange,
                        excluded = intent.excludedStyles,
                        secular = intent.secular,
                    ),
                )
            }
            // Row 651: a request for ONE artist keeps that artist in the queue that continues it (and in the top-up below).
            produced.lockedArtist?.let {
                iad1tya.echo.music.playlistimport.RequestArtistTargets.put(
                    contextId,
                    iad1tya.echo.music.playlistimport.RequestArtistTargets.Lock(it, produced.lockedArtistId),
                )
            }
            // Fila 462: the backing track of ONE song is a closed list (the track and its alternatives): no top-up with other
            // songs, and the queue that continues it must not bring more karaoke of other songs ([RequestKaraokeContexts]).
            val closedKaraoke = produced.karaoke == iad1tya.echo.music.playlistimport.MusicRequestKaraoke.Kind.SONG
            if (closedKaraoke) iad1tya.echo.music.playlistimport.RequestKaraokeContexts.markClosed(contextId)
            val fillWillRun = firstSongs.size < requestedTotal && !closedKaraoke
            alternateArgs = AlternateArgs(
                contextId, prompt, provider, apiKey, baseUrl, model, focus, taste,
                isFamiliar, isPlayed, familiarity, requestedTotal, produced.discoverSeed, oneArtist,
            )
            _last.value = LastMusicRequest(
                produced.name, firstSongs, contextId, fillRunning = fillWillRun,
                reasons = if (reasonsKnown) iad1tya.echo.music.playlistimport.MusicRequestReason.of(firstSongs, isPlayed, isFamiliar, oneArtist, knowsArtists = taste != null) else emptyMap(),
                reasonsKnown = reasonsKnown,
                oneArtist = oneArtist,
                focus = focus, focusRelaxed = selected.relaxed, typed = asked, said = said, chip = chip, fixedFocus = personal != null,
                understood = iad1tya.echo.music.playlistimport.MusicRequestUnderstood.of(
                    iad1tya.echo.music.playlistimport.MusicRequestIntent.parse(
                        iad1tya.echo.music.playlistimport.MusicRequestLive.searchPrompt(prompt),
                    ),
                    iad1tya.echo.music.playlistimport.MusicRequestLive.preference(prompt),
                    prompt = asked,
                    count = intent.count?.let { requestedTotal },
                ).takeUnless { it.isEmpty },
            )
            _state.value = MusicRequestUiState.Ready(produced.name, firstSongs, contextId, replaces = replaces)

            // EL RELLENO EN SEGUNDO PLANO (dueño, 2026-09-22: "que siempre reproduzca de inmediato y
            // en segundo plano agregue 25 canciones"). Lanzado APARTE de `job`, a propósito: `job` es
            // "la espera del primer lote", y el llamante hace `reset()` (que cancela `job`) apenas ve
            // este `Ready` para poder cerrar la hoja — si el relleno viviera en el mismo `job`, ese
            // `reset()` lo mataría antes de que arrancara. Aparte, tampoco bloquea un pedido nuevo: el
            // guard de `request()` solo mira `job`, así que pedir otra cosa mientras esto sigue en
            // marcha no espera a que termine (y su resultado, si llega tarde, trae un contextId viejo
            // que `extendQueueForContext` ya no reconoce si el usuario cambió de cola mientras tanto).
            if (fillWillRun) {
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        fillInBackground(
                            contextId, prompt, requestedTotal, provider, apiKey, baseUrl, model, taste, firstSongs,
                            focus, isFamiliar, isPlayed, familiarity, produced.discoverSeed, oneArtist,
                        )
                    } finally {
                        _last.update { current ->
                            current?.takeIf { it.contextId == contextId }?.copy(fillRunning = false) ?: current
                        }
                    }
                }
            }
        }
    }

    /**
     * Completa hasta [target] canciones para la MISMA petición y las manda por [_extend]. Es un
     * segundo pedido completo (no una continuación del primero: `produce` no expone eso hoy) — mismo
     * prompt y mismo gusto, así que en la práctica trae una versión más larga del mismo resultado; se
     * filtra por id lo que el primer lote ([alreadyPlaying]) ya incluyó para no repetir nada.
     */
    private suspend fun fillInBackground(
        contextId: String,
        prompt: String,
        target: Int,
        provider: String,
        apiKey: String,
        baseUrl: String,
        model: String,
        taste: iad1tya.echo.music.reco.TasteProfile?,
        alreadyPlaying: List<MediaMetadata>,
        focus: MusicRequestFocus,
        isFamiliar: (MediaMetadata) -> Boolean,
        isPlayed: (MediaMetadata) -> Boolean,
        familiarity: (MediaMetadata) -> Double,
        discoverSeed: String?,
        oneArtist: Boolean,
    ) {
        val fuller = runCatching {
            AiPlaylistGenerator.produce(
                database = database,
                prompt = prompt,
                // Fila 361: only what is MISSING — the first batch is already marked recent, so a full
                // count here used to bring 25 new songs on top of the first 8 (a 33-song queue).
                count = MusicRequestFocusFilter.candidatesFor(focus, (target - alreadyPlaying.size).coerceAtLeast(1)),
                provider = provider,
                apiKey = apiKey,
                baseUrl = baseUrl,
                model = model,
                taste = taste,
                context = context,
                lockedArtist = iad1tya.echo.music.playlistimport.RequestArtistTargets.get(contextId)?.name,
                discoverSeed = discoverSeed,
            )
        }.getOrNull()
        // Owner 2026-12-22: with ONE artist and a filter, the rest of the queue keeps the filter too: what the search adds is
        // topped up from the artist's catalogue, and a song that does not fit never comes in through «relaxed».
        val strict = oneArtist && focus != MusicRequestFocus.All
        if (!strict && (fuller == null || fuller.songs.isEmpty())) return
        val already = alreadyPlaying.mapTo(HashSet()) { it.id }
        val kept = keptAtHead?.takeIf { it.first == contextId }?.second
        var pool = MusicRequestFocusFilter.distinctFrom(alreadyPlaying + listOfNotNull(kept), fuller?.songs.orEmpty().filter { it.id !in already })
        val lock = iad1tya.echo.music.playlistimport.RequestArtistTargets.get(contextId)
        if (strict && lock != null) {
            pool = pool + MusicRequestFocusFilter.distinctFrom(
                alreadyPlaying + listOfNotNull(kept) + pool,
                AiPlaylistGenerator.lockedArtistSongs(database, context, prompt, lock),
            )
        }
        val extra = MusicRequestFocusFilter
            .select(focus, pool, isFamiliar, isPlayed, oneArtist, familiarity)
            .songs
            .filter { !strict || MusicRequestFocusFilter.fits(focus, it, isFamiliar, isPlayed, oneArtist) }
            .take((target - alreadyPlaying.size).coerceAtLeast(1))
        if (strict) iad1tya.echo.music.playlistimport.MusicRequestRecents.markServed(extra.map { it.id })
        if (extra.isNotEmpty()) {
            _last.update { current ->
                current?.takeIf { it.contextId == contextId }?.copy(
                    songs = current.songs + extra,
                    // Only when the first list's could be said (what was played was read).
                    reasons = if (!current.reasonsKnown) current.reasons else current.reasons +
                        iad1tya.echo.music.playlistimport.MusicRequestReason.of(extra, isPlayed, isFamiliar, oneArtist, knowsArtists = taste != null),
                ) ?: current
            }
            // Fila 361: straight to the service — the Home card may be gone by now (see MusicRequestFill).
            iad1tya.echo.music.playback.MusicRequestFill.post(contextId, extra)
        }
    }

    /** Cancela lo que haya en marcha y vuelve al estado inicial. */
    fun reset() {
        job?.cancel()
        job = null
        _state.value = MusicRequestUiState.Idle
    }
}

/**
 * La última petición que sonó. [songs] son las que se conocen ahora (el primer lote + lo que ya llegó del relleno);
 * [fillRunning] = el relleno aún puede añadir más, así que guardar ya daría una lista corta; [saved] = ya está en
 * la biblioteca.
 */
data class LastMusicRequest(
    val title: String,
    val songs: List<MediaMetadata>,
    val contextId: String,
    val fillRunning: Boolean,
    val saved: Boolean = false,
    /** El filtro con el que se pidió, y si no pudo cumplirse del todo (la tarjeta lo dice). */
    val focus: MusicRequestFocus = MusicRequestFocus.All,
    val focusRelaxed: Boolean = false,
    /** Fila 436: la SEGUNDA opción (se desliza la tarjeta); se busca solo cuando se llega a ella. */
    val alternate: AlternateOption = AlternateOption.NotAsked,
    /** Owner 2026-12-18: what the request was understood as, said in one line under the list (null: nothing to say). */
    val understood: iad1tya.echo.music.playlistimport.MusicRequestUnderstood? = null,
    /** Owner 2026-12-22: what was typed, to ask it again when the filter changes ([musicRequestRefocus]). */
    val typed: String = "",
    /** The filter chip it was asked with, and whether the words themselves fixed the filter («algo diferente», «lo que más escucho»). */
    val chip: MusicRequestFocus = MusicRequestFocus.All,
    val fixedFocus: Boolean = false,
    /** What was typed or tapped for it: [typed] differs when it was a follow-up read with the request before («más movida»). */
    val said: String = "",
    /** Owner 2026-12-22: why each song is there, by song id (this list, its fill and the second option), said under each row. */
    val reasons: Map<String, iad1tya.echo.music.playlistimport.MusicRequestReason> = emptyMap(),
    /** What was played could be read: the fill and the second option add their [reasons] (an empty map may be a read that worked). */
    val reasonsKnown: Boolean = false,
    /** The request was locked to ONE artist: a mood follow-up cannot change it ([MusicRequestRefine.offersMood]). */
    val oneArtist: Boolean = false,
)

/**
 * Fila 436 (dueño, 2026-10-18: *«que así como muestra el primer resultado, en esas mismas tarjetas pueda deslizar a
 * ver la segunda opción para ver cuál me parece mejor»*). Otra lista para la MISMA petición, sin las canciones de la
 * primera. No se busca hasta que se desliza a ella (red y batería: la mayoría nunca la pide).
 */
sealed interface AlternateOption {
    data object NotAsked : AlternateOption
    data object Loading : AlternateOption
    data object Empty : AlternateOption
    data class Ready(val songs: List<MediaMetadata>, val saved: Boolean = false) : AlternateOption
}

/** Canciones del relleno en segundo plano para sumar a la cola de [contextId]. Ver [MusicRequestViewModel.extend]. */
data class ExtendQueue(val contextId: String, val songs: List<MediaMetadata>)

sealed interface MusicRequestUiState {
    data object Idle : MusicRequestUiState

    /** Buscando. [total] es 0 mientras todavía no se sabe cuántas hay que resolver. */
    data class Working(
        val done: Int,
        val total: Int,
        /** Owner 2026-12-22: the same request with another filter — the context of the list it replaces (null: a new request). */
        val replaces: String? = null,
    ) : MusicRequestUiState

    /**
     * Listo para sonar. El llamante pone la cola con [contextId] y llama a `reset()`; ese mismo id es
     * el que trae [MusicRequestViewModel.extend] cuando llega el relleno en segundo plano, para saber
     * a qué cola sumarlo.
     */
    data class Ready(
        val title: String,
        val songs: List<MediaMetadata>,
        val contextId: String,
        /**
         * Owner 2026-12-22: the same request with another filter — the context of the list it replaces. When that list is still
         * the queue, the song playing goes on and the new list follows it.
         */
        val replaces: String? = null,
    ) : MusicRequestUiState

    /**
     * No se encontró nada. **Un estado propio y no un `Error`**: aquí no hay nada roto que explicar —
     * ni la IA ni la búsqueda dieron canciones para esa descripción — y decirle "error" por una
     * petición demasiado rara sería culpar a la app de algo que no es un fallo.
     */
    data object Empty : MusicRequestUiState
}
