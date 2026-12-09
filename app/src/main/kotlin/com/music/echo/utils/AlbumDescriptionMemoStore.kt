package iad1tya.echo.music.utils

import android.content.Context

/**
 * The [AlbumDescriptionMemo] of each album whose «Acerca de» text the album page saved, in a small preferences file (album id → a few
 * characters and, row 1040, the Wikipedia article's title; no text). Cleared whole past [MAX_ENTRIES]: a lost record only means one
 * more lookup of that album.
 */
object AlbumDescriptionMemoStore {
    private const val FILE = "album_description_memo"
    private const val MAX_ENTRIES = 3000

    fun get(context: Context, albumId: String): AlbumDescriptionMemo? = runCatching {
        AlbumDescriptionMemo.decode(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(albumId, null))
    }.getOrNull()

    fun put(context: Context, albumId: String, memo: AlbumDescriptionMemo) {
        runCatching {
            val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val editor = prefs.edit()
            if (prefs.all.size >= MAX_ENTRIES) editor.clear()
            editor.putString(albumId, memo.encode()).apply()
        }
    }
}

/** Row 1040: the [AlbumCriticMemo] of each album page that read «Lo que dijo la crítica» (album id → what it found, or nothing). */
object AlbumCriticMemoStore {
    private const val FILE = "album_critic_review"
    private const val MAX_ENTRIES = 3000

    fun get(context: Context, albumId: String): AlbumCriticMemo? = runCatching {
        AlbumCriticMemo.decode(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(albumId, null))
    }.getOrNull()

    fun put(context: Context, albumId: String, memo: AlbumCriticMemo) {
        runCatching {
            val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val editor = prefs.edit()
            if (prefs.all.size >= MAX_ENTRIES) editor.clear()
            editor.putString(albumId, memo.encode()).apply()
        }
    }
}
