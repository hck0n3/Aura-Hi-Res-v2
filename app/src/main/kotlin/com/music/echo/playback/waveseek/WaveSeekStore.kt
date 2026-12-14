/*
 * Adapted from Levyra-deepsound (https://github.com/LUC4N3X/Levyra-deepsound), commit 6749643,
 * app/src/main/java/com/luc4n3x/levyra/player/waveseek/WaveSeekStore.kt.
 * Copyright 2026 LUC4N3X and Levyra contributors. SPDX-License-Identifier: GPL-3.0-only
 * Modified for Aura Hi-Res (registry row 1201): the key lives in WaveSeekRules (duration in seconds), 200 recent songs,
 * a save never overwrites a song already kept, and every call is meant for a background thread. See THIRD-PARTY-NOTICES.md.
 */
package iad1tya.echo.music.playback.waveseek

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class WaveSeekIndexUpdate(
    val kept: List<String>,
    val evicted: List<String>,
)

/** The recent-songs index: [touched] moves to the end; the oldest past [limit] are evicted. */
internal fun waveSeekUpdatedIndex(
    existing: List<String>,
    touched: String,
    limit: Int,
): WaveSeekIndexUpdate {
    val maxEntries = limit.coerceAtLeast(1)
    val ordered = existing
        .filter { it.isNotBlank() && it != touched }
        .distinct()
        .toMutableList()
        .apply { add(touched) }
    val dropCount = (ordered.size - maxEntries).coerceAtLeast(0)
    return WaveSeekIndexUpdate(
        kept = ordered.drop(dropCount),
        evicted = ordered.take(dropCount),
    )
}

/**
 * The small disk cache of finished envelopes (about 270 bytes each, the [MAX_ENTRIES] most recent songs). SharedPreferences
 * reads the whole file on first use, so callers stay off the main thread (WaveSeekRuntime and the bar use Dispatchers.IO).
 */
object WaveSeekStore {
    private const val PREFS_NAME = "aura.waveseek"
    private const val INDEX_KEY = "recent"
    internal const val MAX_ENTRIES = 200

    private val _revision = MutableStateFlow(0L)

    /** Bumped on every save, so an open bar reloads the song it shows. */
    val revision: StateFlow<Long> = _revision.asStateFlow()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context, mediaId: String?, durationMs: Long): WaveSeekEnvelope? {
        val key = WaveSeekRules.storageKey(mediaId, durationMs) ?: return null
        val encoded = prefs(context).getString(key, null) ?: return null
        return WaveSeekEnvelope.decodeFromString(encoded)
    }

    fun contains(context: Context, mediaId: String?, durationMs: Long): Boolean {
        val key = WaveSeekRules.storageKey(mediaId, durationMs) ?: return false
        return prefs(context).contains(key)
    }

    /** Keeps [envelope] unless the song already has one: each song's envelope is computed and written once. */
    @Synchronized
    fun save(context: Context, mediaId: String?, durationMs: Long, envelope: WaveSeekEnvelope): Boolean {
        val key = WaveSeekRules.storageKey(mediaId, durationMs) ?: return false
        val prefs = prefs(context)
        if (prefs.contains(key)) return false
        val existing = prefs.getString(INDEX_KEY, null)
            .orEmpty()
            .lineSequence()
            .filter(String::isNotBlank)
            .toList()
        val update = waveSeekUpdatedIndex(existing, key, MAX_ENTRIES)
        val editor = prefs.edit()
            .putString(key, envelope.encodeToString())
            .putString(INDEX_KEY, update.kept.joinToString("\n"))
        update.evicted.forEach(editor::remove)
        editor.apply()
        _revision.value = _revision.value + 1L
        return true
    }
}
