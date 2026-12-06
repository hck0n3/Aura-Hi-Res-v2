package iad1tya.echo.music.utils

/**
 * Row ROWN4B (owner 2026-12-06): «que siempre los vídeos en la lista los ordene arriba y las canciones abajo para que no se
 * vea en desorden». A playlist that mixes videos and songs shows — and plays — its videos first and its songs after.
 *
 * A STABLE partition: each group keeps the order it had (the list's own, the chosen sort, the liked songs first). A list of
 * only songs or only videos comes back as it is. Display and play order only: nothing stored, nor sent to YouTube, changes.
 */
object VideosFirst {

    fun <T> order(items: List<T>, isVideo: (T) -> Boolean): List<T> {
        val (videos, songs) = items.partition(isVideo)
        return if (videos.isEmpty() || songs.isEmpty()) items else videos + songs
    }

    /**
     * Where the shown row [shownIndex] of [shown] sits in the list's stored order ([position]). A drag among the shown rows
     * is committed with these indices, so the stored order (and YouTube's copy) moves exactly as the user moved the row.
     * When the shown rows are already in stored order (no videos first) this is [shownIndex] itself.
     */
    fun <T> storedIndex(shown: List<T>, shownIndex: Int, position: (T) -> Int): Int =
        shown.indices.sortedBy { position(shown[it]) }.indexOf(shownIndex)
}
