package iad1tya.echo.music.utils

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Owner 2026-12-04 (approved plan, point 1: «info: … notas de álbum/canción, créditos y sello»): what Apple Music says about an album
 * ([AppleMusicAlbumPage]: date, label line, notes, Hi-Res / Atmos), an album's notes in a language ([AppleMusicAlbumPage.notesIn], the
 * player's «Sobre el álbum») and a song's credits ([AppleMusicSongCredits]), kept on the phone in the [CompletedDataStore], each with
 * the time it was read. An answer read less than [CHECK_EVERY_MS] ago is final (no request); an older one is only used until the live
 * one comes, and an empty or failed live answer never replaces one that is not. Pure codec and policy, for JVM tests; nothing logged.
 */
object AppleInfoDisk {

    const val CHECK_EVERY_MS = 24 * 60 * 60_000L
    private const val VERSION = 1

    /** [AppleMusicAlbumPage.Info] as kept: the date as ISO text. An empty [appleId] = Apple has no such album. */
    @Serializable
    data class Album(
        val appleId: String,
        val releaseDate: String? = null,
        val copyright: String? = null,
        val notes: String? = null,
        val notesLanguage: String? = null,
        val url: String? = null,
        val lossless: Boolean = false,
        val hiResLossless: Boolean = false,
        val dolbyAtmos: Boolean = false,
        /** Row 1039: matched with Apple's and YouTube's song counts compared ([AppleMusicAlbumPage.similarTrackCount]). */
        val countChecked: Boolean = false,
    )

    /** An album page's notes in one language ("" = it has none) and the language the page came in. */
    @Serializable
    data class Notes(val notes: String, val language: String? = null)

    @Serializable
    private data class Stored<T>(val v: Int, val key: String, val at: Long, val value: T)

    /** A kept answer and when it was read. */
    data class Kept<T>(val value: T, val at: Long) {
        fun fresh(nowMs: Long): Boolean = nowMs - at in 0 until CHECK_EVERY_MS
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val NAME = Regex("[A-Za-z0-9._~-]{1,200}")

    /** The language part of a name: the base language, except Chinese and Portuguese, whose script / region change the text. */
    private fun lang(language: String?): String {
        val tag = language?.trim()?.replace('_', '-')?.replace(Regex("[^A-Za-z0-9-]"), "")?.lowercase().orEmpty()
        val base = InfoLanguage.base(tag)
        return when {
            tag.isEmpty() -> "-"
            base == "zh" || base == "pt" -> tag
            else -> base ?: tag
        }
    }

    fun albumFile(albumId: String, language: String?): String? = "album~$albumId~${lang(language)}".takeIf { NAME.matches(it) }

    fun notesFile(appleAlbumId: String, language: String?): String? = "albumnotes~$appleAlbumId~${lang(language)}".takeIf { NAME.matches(it) }

    fun creditsFile(videoId: String, language: String?): String? = "credits~$videoId~${lang(language)}".takeIf { NAME.matches(it) }

    /** The Apple album id of an album page URL (`…/album/{slug}/{id}`). */
    fun appleIdOf(albumUrl: String): String? = albumUrl.substringBefore('?').trimEnd('/').substringAfterLast('/').takeIf { it.all(Char::isDigit) && it.isNotEmpty() }

    fun <T> encode(serializer: KSerializer<T>, name: String, value: T, at: Long): String =
        json.encodeToString(Stored.serializer(serializer), Stored(VERSION, name, at, value))

    /** [name]'s kept answer, or null for a text that is not a whole one of it. */
    fun <T> decode(serializer: KSerializer<T>, name: String, text: String): Kept<T>? =
        runCatching { json.decodeFromString(Stored.serializer(serializer), text) }.getOrNull()
            ?.takeIf { it.v == VERSION && it.key == name }?.let { Kept(it.value, it.at) }

    /** Whether a live answer [value] is written over [kept]: not when it is empty ([isEmpty]) and the kept one is not. */
    fun <T> replaces(value: T, kept: Kept<T>?, isEmpty: (T) -> Boolean): Boolean = !(isEmpty(value) && kept != null && !isEmpty(kept.value))

    /** File I/O: call off the main thread. */
    fun <T> read(store: CompletedDataStore, name: String, serializer: KSerializer<T>): Kept<T>? =
        store.read(name)?.let { decode(serializer, name, it) }

    /**
     * Writes the live answer [value] read now. When [replaces] says no (an empty answer over a kept one that is not), the kept one stays
     * and only its time is renewed: it was checked now, so it is not asked again before a day (rule 7). File I/O: off the main thread.
     */
    fun <T> write(store: CompletedDataStore, name: String, serializer: KSerializer<T>, value: T, kept: Kept<T>?, isEmpty: (T) -> Boolean) {
        val written = if (replaces(value, kept, isEmpty) || kept == null) value else kept.value
        store.write(name, encode(serializer, name, written, System.currentTimeMillis()))
    }
}
