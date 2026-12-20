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

    /**
     * True unless [profile] plainly rejects [item]; a null profile keeps everything. Pure. Review: a list's title does not say the
     * language of its music («This Is Bad Bunny» reads as English, YouTube Music translates list titles to the app's language), so a
     * list is judged by its style and faith only, never by the language of its title.
     */
    fun fits(profile: SuggestionFit.Profile?, item: YTItem): Boolean {
        if (profile == null) return true
        val entry = entryOf(item) ?: return true
        return SuggestionFit.fits(if (item is PlaylistItem) withoutLanguage(profile) else profile, entry)
    }

    /** [profile] with no language to judge by (its style, faith and era stay). Pure. */
    internal fun withoutLanguage(profile: SuggestionFit.Profile): SuggestionFit.Profile = SuggestionFit.Profile(
        target = profile.target.copy(language = null),
        ownArtists = profile.ownArtists,
        genres = profile.genres,
        secular = profile.secular,
        knowledge = profile.knowledge,
        languages = null,
    )

    /**
     * An album's «Aparece en» (owner chose «Álbum: "Aparece en" filtrado»): a list that names one of the album's artists
     * ([RelatedRelevance.namesPageArtist]) and fits its style, or one whose own words or author plainly match the album's style
     * ([SuggestionFit.verdictOf] MATCH). A generic list («Éxitos de hoy») says neither and is left out. Pure.
     */
    fun appearsOnKeeps(list: PlaylistItem, anchors: RelatedRelevance.Anchors, profile: SuggestionFit.Profile?): Boolean {
        // Review: a list that names the album's artist is about him, whatever its title's words say.
        if (RelatedRelevance.namesPageArtist(list, anchors)) return true
        if (profile == null) return false
        val entry = entryOf(list) ?: return false
        return SuggestionFit.verdictOf(withoutLanguage(profile), entry) == StyleContinuity.Verdict.MATCH
    }
}
