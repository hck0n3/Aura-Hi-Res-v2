package iad1tya.echo.music.reco

import android.content.Context
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.utils.RelatedRelevance

/**
 * Row 1717 (owner 2026-12-20: «Pero veo que no son de acuerdo al contenido. Verifica eso al final de cada lista»; chose «Filtro de
 * estilo en todos»): what the foot of a list page shows is judged by the page's own style, language and faith, with the filter the
 * playlist suggestions already use ([SuggestionFit]). No network: the page's songs and what is stored about their artists. Only
 * positive evidence drops an item ([SuggestionFit.fits]): an unknown style is never held against it.
 */
object FootStyleFit {
    /** A foot item as the filter reads it: an artist by its name, an album by its title and artists, a list by its title and author. Pure. */
    fun entryOf(item: YTItem): SuggestionFit.Entry? = when (item) {
        is ArtistItem -> SuggestionFit.Entry("", listOf(item.title))
        is AlbumItem -> SuggestionFit.Entry(item.title, item.artists.orEmpty().map { it.name })
        is PlaylistItem -> SuggestionFit.Entry(item.title, listOfNotNull(item.author?.name))
        is SongItem -> SuggestionFit.Entry(item.title, item.artists.map { it.name })
        else -> null
    }

    /** A song of the page ([RelatedRelevance.PageSong]) as the filter reads it. Pure. */
    fun entryOf(song: RelatedRelevance.PageSong): SuggestionFit.Entry = SuggestionFit.Entry(song.title, song.artists.map { it.name })

    /**
     * The page's profile from its [songs]: null when it says nothing (too few songs, too mixed, nothing known). Reads the stored
     * knowledge of the artists from disk: call off the main thread, once per page.
     */
    fun profileOf(context: Context, songs: List<SuggestionFit.Entry>): SuggestionFit.Profile? {
        if (songs.size < SuggestionFit.MIN_SONGS) return null
        return runCatching {
            SuggestionFit.profileOf(songs, GenreCache.snapshot(context), knowledge = SuggestionFit.storedKnowledge(context))
        }.getOrNull()?.takeIf { it.judges }
    }

    /** True unless [profile] plainly rejects [item]; a null profile keeps everything. Pure. */
    fun fits(profile: SuggestionFit.Profile?, item: YTItem): Boolean =
        profile == null || entryOf(item)?.let { SuggestionFit.fits(profile, it) } != false

    /**
     * An album's «Aparece en» (owner chose «Álbum: "Aparece en" filtrado»): a list that names one of the album's artists
     * ([RelatedRelevance.namesPageArtist]) and fits its style, or one whose own words or author plainly match the album's style
     * ([SuggestionFit.verdictOf] MATCH). A generic list («Éxitos de hoy») says neither and is left out. Pure.
     */
    fun appearsOnKeeps(list: PlaylistItem, anchors: RelatedRelevance.Anchors, profile: SuggestionFit.Profile?): Boolean {
        if (RelatedRelevance.namesPageArtist(list, anchors)) return fits(profile, list)
        if (profile == null) return false
        val entry = entryOf(list) ?: return false
        return SuggestionFit.verdictOf(profile, entry) == StyleContinuity.Verdict.MATCH
    }
}
