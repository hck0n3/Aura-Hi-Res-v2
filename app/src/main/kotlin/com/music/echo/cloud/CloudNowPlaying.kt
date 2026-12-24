package iad1tya.echo.music.cloud

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Owner 2026-12-24 («desde que le dé reproducir tiene que leer la portada de lo que tenga si no la ha cargado»): the cloud
 * songs the player opens, so the index looks for the cover of the one playing now ([CloudLibraryIndexer]). Ids only.
 */
object CloudNowPlaying {
    private val _opened = MutableSharedFlow<String>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val opened: SharedFlow<String> = _opened.asSharedFlow()

    fun opened(songId: String) {
        _opened.tryEmit(songId)
    }
}
