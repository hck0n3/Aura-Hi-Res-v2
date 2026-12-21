/*
 * ArchiveTune (2026)
 * © Chartreux Westia — github.com/koiverse
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package iad1tya.echo.music.utils

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.datastore.preferences.core.edit
import androidx.documentfile.provider.DocumentFile
import iad1tya.echo.music.constants.ExportedFileUrisKey
import iad1tya.echo.music.constants.ExportedSongIdsKey
import iad1tya.echo.music.constants.ExportedVideoIdsKey
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

fun String.isLocalMediaId(): Boolean {
    return runCatching {
        when (toUri().scheme?.lowercase(Locale.US)) {
            "content", "file", "android.resource" -> true
            // Row 892: a cloud song is the user's own file too, never a catalogue id: no video, radio, related or
            // scrobble lookups by its id. It is NOT playable offline by itself ([isCloudMediaId]).
            iad1tya.echo.music.cloud.CloudSongIds.SCHEME -> true
            else -> false
        }
    }.getOrDefault(false)
}

/** Row 892: a song of the user's cloud. Local in every sense but one: unless downloaded or cached, it needs the network. */
fun String.isCloudMediaId(): Boolean = iad1tya.echo.music.cloud.CloudSongIds.isCloud(this)

fun shareLocalAudio(
    context: Context,
    mediaId: String,
    mimeType: String? = null,
): Boolean {
    val uri = mediaId.toUri()
    val scheme = uri.scheme?.lowercase(Locale.US)
    if (scheme != "content" && scheme != "android.resource") return false

    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType?.takeIf(String::isNotBlank) ?: "audio/*"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newUri(context.contentResolver, null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(shareIntent, null))
    iad1tya.echo.music.reco.SoftLikeLog.record(context, mediaId, iad1tya.echo.music.reco.SoftLikeLog.Source.SHARE) // row 1675
    return true
}

/** Share an already-resolved content/file URI (e.g. from [lookupExportedFileUri]). */
fun shareContentUri(
    context: Context,
    uriString: String,
    mimeType: String? = null,
): Boolean {
    if (uriString.isBlank()) return false
    val uri = uriString.toUri()
    val scheme = uri.scheme?.lowercase(Locale.US)
    if (scheme != "content" && scheme != "file" && scheme != "android.resource") return false

    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType?.takeIf(String::isNotBlank) ?: "*/*"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newUri(context.contentResolver, null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(shareIntent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    return true
}

/**
 * Parses the persisted export map (`id\u001Furi\u001E…`, see [ExportedFileUrisKey]).
 */
fun parseExportedFileUriMap(raw: String): Map<String, String> {
    if (raw.isBlank()) return emptyMap()
    return raw.split('\u001E')
        .mapNotNull { entry ->
            val sep = entry.indexOf('\u001F')
            if (sep <= 0) null
            else entry.substring(0, sep) to entry.substring(sep + 1)
        }
        .filter { it.first.isNotBlank() && it.second.isNotBlank() }
        .toMap()
}

/** True when [uriString] is a readable content/file export the player can open offline. */
fun exportedFileUriExists(context: Context, uriString: String): Boolean {
    if (uriString.isBlank()) return false
    val uri = uriString.toUri()
    return when (uri.scheme?.lowercase(Locale.US)) {
        "content" -> {
            runCatching {
                val fd = context.contentResolver.openAssetFileDescriptor(uri, "r")
                val len = fd?.use { it.length } ?: 0L
                if (len > 0L) true
                else if (len == android.content.res.AssetFileDescriptor.UNKNOWN_LENGTH) {
                    DocumentFile.fromSingleUri(context, uri)?.let { it.exists() && it.length() > 0L } == true
                } else false
            }.getOrDefault(false)
        }
        "file" -> {
            runCatching {
                val f = java.io.File(uri.path ?: return false)
                f.exists() && f.length() > 0L
            }.getOrDefault(false)
        }
        else -> false
    }
}

/**
 * Looks up the SAF URI persisted after a successful export for [songId].
 * Encoding: `id\u001Furi\u001Eid\u001Furi` (see [ExportedFileUrisKey]).
 */
suspend fun lookupExportedFileUri(context: Context, songId: String): String? {
    if (songId.isBlank()) return null
    val raw = context.dataStore.data.first()[ExportedFileUrisKey].orEmpty()
    return parseExportedFileUriMap(raw)[songId]
}

/**
 * Compartir LA CANCIÓN que suena, con la misma escalera para todos los sitios que lo ofrezcan.
 *
 * Extraído del menú “Más” del reproductor cuando el dueño pidió un botón de compartir en el
 * reproductor a pantalla completa (2026-09-17): duplicar el cuerpo habría dejado dos comportamientos
 * que se separan a la primera corrección — uno mandando el fichero y el otro el enlace.
 *
 * Un tema LOCAL se comparte como fichero de audio. Cualquier otra canción abre la ventana de elección
 * (fila 520): enlace, MP3 y —si tiene vídeo— vídeo; lo ya guardado se manda al momento y lo que no, se
 * guarda al elegirlo y luego se abre el menú de compartir del sistema.
 *
 * @return true si se abrió un selector de compartir.
 */
suspend fun shareSong(
    context: Context,
    songId: String,
    title: String,
    artists: List<String>,
    isLocalTrack: Boolean,
    isExported: Boolean,
    isExportedVideo: Boolean,
    album: String = "",
    thumbnailUrl: String = "",
    hasVideo: Boolean = isExportedVideo,
): Boolean {
    // Row 893: a cloud song has neither a catalogue link nor a phone file to send.
    if (songId.isBlank() || songId.isCloudMediaId()) return false
    if (shareSongFileDirectly(context, songId, isLocalTrack)) return true
    // Row 520 (owner 2026-10-29): the choice — link, MP3, and video when the song has one — is asked EVERY time, here, for
    // every caller. [isExported] / [isExportedVideo] are only hints now: the sheet reads what is saved by itself.
    iad1tya.echo.music.ui.newui.ShareChoiceState.open(
        iad1tya.echo.music.ui.newui.ShareSongRequest(
            songId = songId,
            title = title,
            artists = artists,
            album = album,
            thumbnailUrl = thumbnailUrl,
            hasVideo = hasVideo,
        ),
    )
    return true
}

/**
 * Owner 2026-12-21: «en videos descargados… que me deje compartir el video a otras redes sociales; me sale compartir
 * enlace, MP3 y video, no tiene lógica». A song that is ALREADY a video file on the phone («Vídeos exportados») goes
 * straight to the system share sheet as that video; a local audio track as its audio file. Anything else returns false and
 * the caller opens the link / MP3 / video choice (row 520). A podcast episode shares its own address.
 *
 * @return true if a system share sheet was opened.
 */
suspend fun shareSongFileDirectly(context: Context, songId: String, isLocalTrack: Boolean): Boolean {
    if (songId.isBlank() || songId.isCloudMediaId()) return false
    // A podcast episode's id is its own audio address: a YouTube link or export built from it is broken.
    if (songId.startsWith("http", ignoreCase = true)) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, songId)
        }
        context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }
    if (shareExportedVideoFile(context, songId)) return true
    return isLocalTrack && shareLocalAudio(context, songId)
}

/**
 * Shares the saved video file of [songId] when it is in «Vídeos exportados» and the file is still there and really is a
 * video (one id keeps one file: a later MP3 export of the same song replaces the video in [ExportedFileUrisKey]).
 */
private suspend fun shareExportedVideoFile(context: Context, songId: String): Boolean {
    val prefs = context.dataStore.data.first()
    val isExportedVideo = prefs[ExportedVideoIdsKey].orEmpty().split(',').any { it.trim() == songId }
    if (!isExportedVideo) return false
    val uri = parseExportedFileUriMap(prefs[ExportedFileUrisKey].orEmpty())[songId]
        ?: songId.takeIf { it.isLocalMediaId() }
        ?: return false
    val mimeType = withContext(Dispatchers.IO) {
        if (!exportedFileUriExists(context, uri)) return@withContext null
        runCatching { context.contentResolver.getType(uri.toUri()) }.getOrNull()
            ?: "video/mp4".takeIf { uri.substringBefore('?').endsWith(".mp4", ignoreCase = true) }
    }
    if (mimeType == null || !mimeType.startsWith("video/")) return false
    if (!shareContentUri(context, uri, mimeType)) return false
    iad1tya.echo.music.reco.SoftLikeLog.record(context, songId, iad1tya.echo.music.reco.SoftLikeLog.Source.SHARE) // row 1675
    return true
}

/**
 * Removes an exported video from Aura lists AND deletes the SAF/file on storage when possible.
 * @return true if the library entry was removed (file delete is best-effort).
 */
suspend fun deleteExportedVideo(context: Context, songId: String): Boolean {
    if (songId.isBlank()) return false
    val uriString = lookupExportedFileUri(context, songId)
    var fileDeleted = false
    if (!uriString.isNullOrBlank()) {
        val uri = uriString.toUri()
        fileDeleted = runCatching {
            when (uri.scheme?.lowercase(Locale.US)) {
                "content" -> DocumentFile.fromSingleUri(context, uri)?.delete() == true
                "file" -> {
                    val path = uri.path ?: return@runCatching false
                    java.io.File(path).takeIf { it.exists() }?.delete() == true
                }
                else -> false
            }
        }.getOrDefault(false)
        if (!fileDeleted) {
            // Last resort: open + truncate isn't reliable; try contentResolver.delete
            fileDeleted = runCatching {
                context.contentResolver.delete(uri, null, null) > 0
            }.getOrDefault(false)
        }
    }
    context.dataStore.edit { prefs ->
        fun stripCsv(key: androidx.datastore.preferences.core.Preferences.Key<String>) {
            val cur = prefs[key].orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() && it != songId }
            if (cur.isEmpty()) prefs.remove(key) else prefs[key] = cur.joinToString(",")
        }
        stripCsv(ExportedVideoIdsKey)
        stripCsv(ExportedSongIdsKey)
        val map = parseExportedFileUriMap(prefs[ExportedFileUrisKey].orEmpty()).toMutableMap()
        map.remove(songId)
        if (map.isEmpty()) {
            prefs.remove(ExportedFileUrisKey)
        } else {
            prefs[ExportedFileUrisKey] = map.entries.joinToString("\u001E") { (id, u) ->
                "$id\u001F$u"
            }
        }
    }
    return true
}
