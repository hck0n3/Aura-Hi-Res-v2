package iad1tya.echo.music.ui.newui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.constants.ImportedPlaylistIdsKey
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.reco.AutoRecoPlaylistWorker
import iad1tya.echo.music.reco.WeeklyDiscoveryWorker
import iad1tya.echo.music.releaseradar.RadarPlaylist
import iad1tya.echo.music.utils.LibraryPinKind
import iad1tya.echo.music.utils.dataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/*
 * Registry 961 — owner 2026-12-06: «Las portadas de las listas de Spotify y Apple me gustan mucho, pero las de YouTube Music
 * son muy básicas: haz un rediseño más premium para las portadas de todas las playlists que genera YouTube Music y las que
 * genera Aura, ambas con el mismo estilo nuevo».
 *
 * One cover for the lists a SERVICE makes, in the manner of Spotify's and Apple Music's «Mix» covers: the list's own artwork as
 * a card on a ground in that artwork's colours and the list's name in bold at the foot (Aura's lists also carry the «AURA» mark;
 * YouTube's name is not written, owner decision A1 / rows 815, 867, 868). It is only DRAWN, never stored: `thumbnailUrl` keeps
 * YouTube's image (OnlinePlaylistViewModel.refreshStoredThumbnail) and the screens' colours (row 360) keep the real artwork.
 *
 * Which lists wear it ([auraYtListOrigin], [auraLocalListOrigin]):
 *  · YouTube Music — ids `RD…` (its mixes, radios and its editorial `RDCLAK` lists; a browse id's `VL` dropped).
 *  · Aura — `AURA_AI_RECS`, `AURA_WEEKLY`, and the lists Aura saves for the user (AI generator, «Tu año en Aura», «Pedir
 *    música»), created with [PlaylistEntity.generateAuraPlaylistId].
 * Everything else keeps its cover: the user's own lists, the Spotify/Apple copies, Me gusta, Descargado, Mi top, En caché (the
 * 2×2 mosaic of row 458). A cover the user chose with the ✎ editor always wins.
 * Registry 979 overrides the first of those: the user's own lists whose cover comes from YouTube wear the «marco»
 * ([AuraCoverOrigin.Frame], AuraFramedCover.kt), as do the artist's own playlists on an artist's page.
 * Registry 1002 (owner 2026-12-06: «Todos los estilos de las listas que yo cree más las que crea YouTube Music las quiero con
 * los marcos») replaces this file's gradient with the «marco» for every list above, adds the lists YouTube Music's own channel
 * publishes (`PL…`, by their author) and the lists saved in the library ([AuraSavedLists]), and draws it on every list page.
 */

/** Who made a list that wears the generated cover; [Frame] is registry 979's «marco» (AuraFramedCover.kt). */
enum class AuraCoverOrigin { YouTubeMusic, Aura, Frame }

/** A generated cover to draw: who made the list, its name, and whether the name (and Aura's mark) are written on it. */
@Immutable
data class AuraGeneratedCover(
    val origin: AuraCoverOrigin,
    val title: String,
    /** False: only the colour and the photo (row 1002: no screen asks for it since the list pages draw the frame whole). */
    val lettering: Boolean = true,
    /** The card draws a badge in the top-left corner (the «Fijado» pin, the type pill). */
    val badgeTopStart: Boolean = false,
    /** The card draws a button in the bottom-right corner (the ✎ «Cambiar portada»): the name ends before it. */
    val buttonBottomEnd: Boolean = false,
    /** The list the frame's colour comes from (its YouTube id when it has one, else its own). */
    val frameKey: String? = null,
    /**
     * Row 1236 review: the picture drawn in the frame is the list's OWN (its YouTube thumbnail), so a YouTube 2×2 collage is cut to its
     * first cover ([AuraCollageTopLeft], row 1236). False: a song's cover standing in for a list with none (a library list without
     * a picture of its own, «Tu año en Aura»'s lists) — drawn as it comes, never cut (a song's artwork can be a real 2×2).
     */
    val ownArt: Boolean = true,
)

/** A YouTube list by its id (or browse id): YouTube Music made the `RD…` ones. Pure, for test. */
internal fun auraYtListOrigin(id: String?): AuraCoverOrigin? =
    if (id != null && id.removePrefix("VL").startsWith("RD")) AuraCoverOrigin.YouTubeMusic else null

/**
 * Row 1005 (owner 2026-12-07): a community list, made by another YouTube user ([key] without `VL`: `PL…`, never a podcast `MPSP…` nor
 * an album `OLAK5uy_…`) and not editable, with YouTube's artwork. A cover uploaded by hand stays bare: Aura cannot tell the creator's
 * from the user's own ✎ (row 1002). Pure, for test.
 */
internal fun auraCommunityListFramed(key: String, isEditable: Boolean, thumbnail: String?): Boolean =
    !isEditable && key.startsWith("PL") && auraFrameArtFromYoutube(thumbnail)

/** A list known only by its id (a YouTube list, or one of Aura's pinned by its library id), with no library row to read. */
private fun auraListOriginById(id: String, thumbnailUrl: String?): AuraCoverOrigin? =
    auraYtListOrigin(id) ?: auraLocalListOrigin(id, null, thumbnailUrl)

/**
 * A library list: Aura's own ids first, else the YouTube list it is a copy of. A cover the user chose wins — the two markers
 * `OnlinePlaylistViewModel.refreshStoredThumbnail` already reads (a custom YouTube upload or a local crop). Pure, for test.
 */
internal fun auraLocalListOrigin(id: String, browseId: String?, thumbnailUrl: String?): AuraCoverOrigin? = when {
    thumbnailUrl != null && (thumbnailUrl.contains("studio_square_thumbnail") || thumbnailUrl.contains("content://")) -> null
    id == AutoRecoPlaylistWorker.PLAYLIST_ID || id == WeeklyDiscoveryWorker.PLAYLIST_ID || id == RadarPlaylist.PLAYLIST_ID -> AuraCoverOrigin.Aura
    PlaylistEntity.isAuraPlaylistId(id) -> AuraCoverOrigin.Aura
    else -> auraYtListOrigin(browseId)
}

/** A cover whose frame takes its colour from [listId] (its YouTube id when it has one), so every screen draws the same frame. */
internal fun auraListCover(origin: AuraCoverOrigin, title: String, listId: String) =
    AuraGeneratedCover(origin, title, frameKey = listId.removePrefix("VL"))

/**
 * A YouTube list: YouTube Music's (`RD…`, or published by its own channel), Aura's pinned by its library id, the account's own,
 * or one saved in the library ([AuraListMarks.framed], the user's or someone else's). Never one whose saved row has a cover the
 * user chose ([AuraListMarks.custom]); an imported copy ([AuraListMarks.imported]) is not framed as the user's own.
 */
internal fun auraGeneratedCoverFor(playlist: PlaylistItem, marks: AuraListMarks = AuraSavedLists.marks): AuraGeneratedCover? {
    val key = playlist.id.removePrefix("VL")
    if (key in marks.custom) return null
    val origin = auraListOriginById(playlist.id, playlist.thumbnail)
        ?: AuraCoverOrigin.YouTubeMusic.takeIf {
            auraYtMusicAuthor(playlist.author?.name) || playlist.subtitleRuns.orEmpty().any { auraYtMusicAuthor(it.trim()) }
        }
        ?: AuraCoverOrigin.Frame.takeIf {
            key !in marks.imported && (
                auraOwnYtListFramed(playlist.id, playlist.isEditable, playlist.thumbnail) ||
                    (key in marks.framed && auraFrameArtFromYoutube(playlist.thumbnail)) ||
                    // Row 1005 (owner 2026-12-07): a community list (`PL…`, made by another user) wears the frame everywhere, once
                    // the library's marks are read (no frame that comes and goes over the user's own ✎ cover on a cold start).
                    (marks.loaded && auraCommunityListFramed(key, playlist.isEditable, playlist.thumbnail))
                )
        }
    return origin?.let { auraListCover(it, playlist.title, playlist.id) }
}

internal fun auraGeneratedCoverFor(playlist: PlaylistEntity, imported: Set<String> = AuraSavedLists.marks.imported): AuraGeneratedCover? =
    (
        auraLocalListOrigin(playlist.id, playlist.browseId, playlist.thumbnailUrl)
            ?.let { auraListCover(it, playlist.name, playlist.browseId ?: playlist.id) }
            ?: auraFramedCover(playlist.name, playlist.browseId ?: playlist.id).takeIf {
                playlist.id !in imported && playlist.browseId?.removePrefix("VL") !in imported &&
                    auraOwnListFramed(playlist.id, playlist.isEditable, playlist.browseId, playlist.thumbnailUrl)
            }
        // Row 1236 review: without a picture of its own the frame draws its first song's cover ([Playlist.thumbnails]): never cut.
        )?.copy(ownArt = playlist.thumbnailUrl != null)

/** Biblioteca ▸ Fijados: the library list the pin is, or a YouTube Music list pinned from its own menu without saving it. */
internal fun auraGeneratedCoverFor(resolved: AuraResolvedPin): AuraGeneratedCover? = when {
    resolved.playlist != null -> auraGeneratedCoverFor(resolved.playlist.playlist)
    resolved.pin.kind == LibraryPinKind.PLAYLIST ->
        auraListOriginById(resolved.pin.id, resolved.pin.thumbnailUrl)?.let { auraListCover(it, resolved.title, resolved.pin.id) }
            // Row 1005: a community list pinned from its menu without saving it.
            ?: auraFramedCover(resolved.title, resolved.pin.id).takeIf {
                AuraSavedLists.marks.loaded && resolved.pin.id.removePrefix("VL") !in AuraSavedLists.marks.imported &&
                    auraCommunityListFramed(resolved.pin.id.removePrefix("VL"), isEditable = false, resolved.pin.thumbnailUrl)
            }
    else -> null
}

/**
 * Inicio's pinned lists (phone and TV). A list pinned from its library menu is pinned by its LOCAL id, which does not say who
 * made it, so its library row is read: once per set of pins, off the main thread, nothing per frame. Until then, and for a list
 * pinned by its YouTube id that is not saved in the library, the id alone decides.
 */
@Composable
internal fun rememberAuraPinnedCovers(pins: List<YTItem>): Map<String, AuraGeneratedCover> {
    val database = LocalDatabase.current
    val lists = remember(pins) { pins.filterIsInstance<PlaylistItem>() }
    // Row 1005: read again once the library's marks are, so a community list pinned on a cold start gets its frame.
    val marksLoaded = AuraSavedLists.marks.loaded
    val byId = remember(lists, marksLoaded) { lists.mapNotNull { pin -> auraGeneratedCoverFor(pin)?.let { pin.id to it } }.toMap() }
    val covers by produceState(byId, lists, marksLoaded) {
        value = try {
            withContext(Dispatchers.IO) {
                lists.mapNotNull { pin ->
                    // Registry 979: a list pinned by its YouTube id is read as Biblioteca ▸ Fijados reads it (its saved row).
                    val local = database.playlist(pin.id).first()
                        ?: database.playlistByBrowseId(pin.id.removePrefix("VL")).first()?.takeIf { it.playlist.bookmarkedAt != null }
                    (if (local != null) auraGeneratedCoverFor(local.playlist) else auraGeneratedCoverFor(pin))?.let { pin.id to it }
                }.toMap()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            byId
        }
    }
    return covers
}

/** Below this frame the cover is a thumbnail: the frame's colour, the photo and Aura's mark, without the name. */
internal val AURA_GENERATED_TEXT_MIN = 100.dp

/** [AuraGeneratedCover.buttonBottomEnd]: the ✎ (OverlayEditButton) ends 44 dp from the right (8 + 36 dp). */
internal val AURA_GENERATED_BUTTON_CLEAR = 52.dp


/**
 * The cover drawn inside [AuraCover]'s frame (which clips it and draws the Apple edge over it). Registry 1002: every list that
 * wears a generated cover wears the «marco» ([AuraFramedArt]), whoever made it. [frame] is that frame's width.
 */
@Composable
internal fun AuraGeneratedArt(
    cover: AuraGeneratedCover,
    artUrl: String?,
    seed: String,
    frame: Dp,
    decodeTo: Int,
    modifier: Modifier = Modifier,
) {
    AuraFramedArt(cover = cover, artUrl = artUrl, seed = seed, frame = frame, decodeTo = decodeTo, modifier = modifier)
}

/**
 * Registry 1002, what the library knows about a list that YouTube does not say on Inicio, Buscar or its own page: [framed], the
 * YouTube ids of the saved lists (the user's own and other people's) that wear the frame; [custom], those whose saved row has a
 * cover the user chose with the ✎ (a local crop, kept when its upload failed, or a custom upload); [imported], the library and
 * YouTube ids of the copies made by an import ([ImportedPlaylistIdsKey]), which are not framed as the user's own.
 */
@Immutable
internal data class AuraListMarks(
    val framed: Set<String> = emptySet(),
    val custom: Set<String> = emptySet(),
    val imported: Set<String> = emptySet(),
    /** False until [AuraSavedListsSync] has read the library once (row 1005). */
    val loaded: Boolean = true,
)

/** Snapshot state: a screen that reads [marks] is drawn again when it changes. */
internal object AuraSavedLists {
    var marks: AuraListMarks by mutableStateOf(AuraListMarks(loaded = false))
}

/**
 * Keeps [AuraSavedLists] in step with the library: one query on the playlist table (read again only when that table changes) and
 * the imported-ids preference, worked off the main thread.
 */
@Composable
internal fun AuraSavedListsSync() {
    val database = LocalDatabase.current
    val context = LocalContext.current
    LaunchedEffect(database, context) {
        val imported = context.dataStore.data.map { it[ImportedPlaylistIdsKey].orEmpty() }.distinctUntilChanged()
        combine(database.savedOnlinePlaylists(), imported) { rows, importedIds ->
            AuraListMarks(
                framed = rows.filter { auraGeneratedCoverFor(it, importedIds) != null }
                    .mapNotNullTo(HashSet()) { it.browseId?.removePrefix("VL") },
                custom = rows.filter { row ->
                    row.thumbnailUrl?.let { it.contains("content://") || it.contains("studio_square_thumbnail") } == true
                }.mapNotNullTo(HashSet()) { it.browseId?.removePrefix("VL") },
                imported = importedIds,
            )
        }
            .flowOn(Dispatchers.Default)
            .distinctUntilChanged()
            .collect { AuraSavedLists.marks = it }
    }
}
