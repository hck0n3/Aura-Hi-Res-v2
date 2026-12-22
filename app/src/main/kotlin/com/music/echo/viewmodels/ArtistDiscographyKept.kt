package iad1tya.echo.music.viewmodels

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Row 1785 (owner 2026-12-22: «una vez que termine… a menos que haya algo nuevo solo pone lo nuevo, no vuelve a hacer todo desde el
 * inicio»): an artist's «Ver todo» Albums / Singles list as its completion left it, kept on the phone in the
 * [iad1tya.echo.music.utils.CompletedDataStore] as [nameOf], so an open after the app was closed shows it at once, as it was. It is
 * checked against its sources again only when [due]: another «hide videos» setting (explicit songs are never hidden), at least
 * [ArtistCompletedData.CHECK_EVERY_MS] old, or built on a bad network ([degraded], at most [MAX_DEGRADED_CHECKS] checks in a row) —
 * and that check only adds what is new, in place ([withNew]), never redoing or reordering what is shown (a clean check also drops
 * what its sources no longer have and swaps in a release's better album, in place). [builds]: the releases its
 * searches answered with nothing ([ArtistReleaseBuilds]). Pure, for JVM tests.
 */
@Serializable
internal data class ArtistDiscographyKept(
    val v: Int,
    val key: String,
    val items: List<YTItem>,
    val hideExplicit: Boolean,
    val hideVideoSongs: Boolean,
    val degraded: Boolean,
    val savedAt: Long,
    val checks: Int = 0,
    val builds: List<Build> = emptyList(),
) {
    /** One [ArtistReleaseBuilds.Candidate], its list key as [ArtistLists.Key.value]. */
    @Serializable
    data class Build(val key: String, val title: String, val author: String? = null, val artwork: String? = null, val year: Int? = null)

    fun due(hideVideoSongs: Boolean, nowMs: Long): Boolean =
        this.hideVideoSongs != hideVideoSongs ||
            nowMs - savedAt !in 0 until ArtistCompletedData.CHECK_EVERY_MS || (degraded && checks < MAX_DEGRADED_CHECKS)

    fun candidates(): List<ArtistReleaseBuilds.Candidate> =
        builds.mapNotNull { b -> ArtistLists.parseKey(b.key)?.let { ArtistReleaseBuilds.Candidate(it, b.title, b.author, b.artwork, b.year) } }

    companion object {
        const val VERSION = 1

        /** A list built on a bad network is checked again on its next opens, at most this many times before its daily check. */
        const val MAX_DEGRADED_CHECKS = 3

        const val PREFIX = "disco~"
        private val json = Json { ignoreUnknownKeys = true }

        /** [listKey]: the list's memory key (artist, browse id and params): a file name of letters, digits, `.`, `-`, `_` and `~`. */
        fun nameOf(listKey: String): String =
            PREFIX + listKey.replace(Regex("[^A-Za-z0-9._-]"), "_").take(150) + "~" + Integer.toHexString(listKey.hashCode())

        fun buildsOf(candidates: List<ArtistReleaseBuilds.Candidate>): List<Build> =
            candidates.map { Build(it.key.value, it.title, it.author, it.artwork, it.year) }

        fun encode(kept: ArtistDiscographyKept): String = json.encodeToString(serializer(), kept)

        /** [listKey]'s kept list, or null for a text that is not a whole one of it (another list, another version, no items). */
        fun decode(listKey: String, text: String): ArtistDiscographyKept? =
            runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
                ?.takeIf { it.v == VERSION && it.key == listKey && it.items.isNotEmpty() }

        /**
         * [kept] as shown, with what [fresh] (a later completion) has that it lacks: each new item right after the item [fresh] puts
         * before it (first when none), so nothing shown moves. A kept playlist whose release [fresh] has as a real album ([titleKey]) is
         * swapped for that album in its place; another copy of a release already shown is not added. Only a [clean] run (not degraded)
         * corrects what is kept: a kept album whose release it has as another album is swapped in place, and what it no longer has goes.
         */
        fun withNew(kept: List<YTItem>, fresh: List<YTItem>, titleKey: (String) -> String, clean: Boolean = false): List<YTItem> {
            val out = kept.toMutableList()
            val seen = kept.mapTo(HashSet()) { it.id }
            val releases = kept.filter { it is AlbumItem || it is PlaylistItem }.mapTo(HashSet()) { titleKey(it.title) }
            for ((index, item) in fresh.withIndex()) {
                if (item.id in seen) continue
                val release = item is AlbumItem || item is PlaylistItem
                val title = if (release) titleKey(item.title) else null
                if (item is AlbumItem) {
                    val replaced = out.indexOfFirst {
                        (it is PlaylistItem || (clean && it is AlbumItem && fresh.none { f -> f.id == it.id })) && titleKey(it.title) == title
                    }
                    if (replaced >= 0) {
                        out[replaced] = item
                        seen += item.id
                        continue
                    }
                }
                if (title != null && title in releases) continue
                val shown = out.mapTo(HashSet()) { it.id }
                val before = (index - 1 downTo 0).map { fresh[it].id }.firstOrNull { it in shown }
                out.add(before?.let { id -> out.indexOfFirst { it.id == id } + 1 } ?: 0, item)
                seen += item.id
                title?.let { releases += it }
            }
            if (!clean) return out
            val freshIds = fresh.mapTo(HashSet()) { it.id }
            return out.filter { it.id in freshIds }
        }
    }
}
