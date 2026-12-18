package iad1tya.echo.music.reco

import android.content.Context
import iad1tya.echo.music.constants.OnboardingGenresKey
import iad1tya.echo.music.utils.dataStore
import kotlinx.coroutines.flow.first

/**
 * Bridges the first-run "¿Qué géneros te gustan?" step into the recommendation engine. The onboarding chips
 * are Spanish labels; iTunes (which the taste engine learns genres from) uses English primaryGenreName
 * values — so we map them, then [AffinityEngine] seeds those genres as baseline affinity. Previously the
 * onboarding selection was saved but never read (dead write).
 */
object OnboardingGenres {
    private val MAP = mapOf(
        "Pop" to "Pop",
        "Rock" to "Rock",
        "Hip-Hop / Rap" to "Hip-Hop/Rap",
        "R&B" to "R&B/Soul",
        "Electrónica" to "Electronic",
        "Reggaetón" to "Latin",
        "Latina" to "Latin",
        "Trap" to "Hip-Hop/Rap",
        "K-Pop" to "K-Pop",
        "Indie" to "Alternative",
        "Jazz" to "Jazz",
        "Clásica" to "Classical",
        "Country" to "Country",
        "Metal" to "Metal",
        "Cristiana / Gospel" to "Christian & Gospel",
        "Salsa" to "Latin",
        "Bachata" to "Latin",
        "Banda / Regional" to "Latin",
        "Blues" to "Blues",
        "Folk" to "Singer/Songwriter",
        "Punk" to "Alternative",
        "Soul" to "R&B/Soul",
        "Funk" to "R&B/Soul",
        "Lo-fi" to "Electronic",
    )

    /** Row 1685: how many of the picked genres the welcome's artist step searches artists for, and how many artists it shows. */
    const val MAX_ARTIST_SEARCHES = 3
    const val MAX_SUGGESTED_ARTISTS = 30

    /**
     * Row 1685 (owner 2026-12-18, «Artistas en la bienvenida»): the picked genre chips ([raw], as stored in `OnboardingGenresKey`)
     * as artist searches, in the order they were stored, at most [MAX_ARTIST_SEARCHES]. The chip's own words, the same search the
     * artist step's suggestion chips already run; « / » becomes a space («Hip-Hop / Rap» → «Hip-Hop Rap»). Unknown labels are skipped.
     */
    fun artistSearchTerms(raw: String?): List<String> = raw.orEmpty().split(",")
        .map { it.trim() }
        .filter { it in MAP }
        .distinct()
        .take(MAX_ARTIST_SEARCHES)
        .map { it.replace(" / ", " ") }

    /** Row 1685: one from each genre's results in turn (so every picked genre shows up top), each artist once, at most [max]. */
    fun <T> interleave(lists: List<List<T>>, key: (T) -> String, max: Int = MAX_SUGGESTED_ARTISTS): List<T> {
        val out = ArrayList<T>()
        val seen = HashSet<String>()
        var i = 0
        while (out.size < max && lists.any { i < it.size }) {
            for (list in lists) {
                val item = list.getOrNull(i) ?: continue
                if (seen.add(key(item))) out += item
                if (out.size >= max) break
            }
            i++
        }
        return out
    }

    /** The user's onboarding genre picks, mapped to iTunes genre names (empty if none / not chosen). */
    suspend fun itunesGenres(context: Context): List<String> = runCatching {
        val raw = context.dataStore.data.first()[OnboardingGenresKey].orEmpty()
        raw.split(",").map { it.trim() }.mapNotNull { MAP[it] }.distinct()
    }.getOrDefault(emptyList())
}
