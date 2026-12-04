package iad1tya.echo.music.utils.discovery

import java.text.Normalizer

/**
 * Owner 2026-12-04 («Esto no me gusta que los géneros tengan esas portadas… Como Apple Music»): which of Apple Music's own genre,
 * mood and decade artworks a YouTube Music genre / mood tile shows. Pure (tested on the JVM): [appleMatch] only chooses among the
 * artworks the caller read ([DiscoveryRepository.appleCategoryArt], English names); nothing is fetched here.
 *
 * Order: the explicit [TABLE] (YouTube's Spanish and English names → Apple's English names, best first), then the same name.
 */
object GenreTileArt {

    /** A name compared: lower case, no accents, no invisible marks, every run of other signs one space («R&B y soul» → «r b y soul»). */
    fun normalize(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
            .lowercase()
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()

    /** Apple's English names of its rooms «Browse by Genre», «Decades» and «Moods and Activities» (read 2026-12-04, «mx» and «us»). */
    private val TABLE: Map<String, List<String>> = listOf(
        // Genres
        "R&B y soul" to listOf("R&B", "Soul/Funk"),
        "R&B & Soul" to listOf("R&B", "Soul/Funk"),
        "Soul" to listOf("Soul/Funk"),
        "Funk" to listOf("Soul/Funk"),
        "Cristiana y góspel" to listOf("Christian", "Gospel"),
        "Christian & Gospel" to listOf("Christian", "Gospel"),
        "Cristiana" to listOf("Christian"),
        "Bachata" to listOf("Música Tropical"),
        "Salsa" to listOf("Música Tropical"),
        "Tropical" to listOf("Música Tropical"),
        "Hip-hop" to listOf("Hip-Hop/Rap", "Hip-Hop"),
        "Hip-hop y rap" to listOf("Hip-Hop/Rap", "Hip-Hop"),
        "Rap" to listOf("Hip-Hop/Rap", "Hip-Hop"),
        "Latina" to listOf("Latin"),
        "Música latina" to listOf("Latin"),
        "Reguetón" to listOf("Urbano Latino", "Latin"),
        "Reggaeton" to listOf("Urbano Latino", "Latin"),
        "Urbano latino" to listOf("Urbano Latino"),
        "Música mexicana" to listOf("Música Mexicana"),
        "Regional mexicano" to listOf("Música Mexicana"),
        "Pop latino" to listOf("Pop Latino", "Spanish Pop"),
        "Pop en español" to listOf("Spanish Pop", "Pop Latino"),
        "Rock en español" to listOf("Spanish Rock", "Alternativo en Español"),
        "Clásica" to listOf("Classical"),
        "Música clásica" to listOf("Classical"),
        "Country y americana" to listOf("Country", "Americana"),
        "Country & Americana" to listOf("Country", "Americana"),
        "Dance y electrónica" to listOf("Dance", "Electronic"),
        "Dance & Electronic" to listOf("Dance", "Electronic"),
        "Electrónica" to listOf("Electronic"),
        "Indie y alternativa" to listOf("Indie", "Alternative"),
        "Indie & Alternative" to listOf("Indie", "Alternative"),
        "Alternativa" to listOf("Alternative"),
        "Folk y acústica" to listOf("Acoustic"),
        "Folk & Acoustic" to listOf("Acoustic"),
        "Acústica" to listOf("Acoustic"),
        "Reggae y caribeña" to listOf("Reggae"),
        "Reggae & Caribbean" to listOf("Reggae"),
        "Familia" to listOf("Family", "Kids"),
        "Infantil" to listOf("Kids", "Family"),
        "Bandas sonoras y musicales" to listOf("Film, TV & Stage"),
        "Soundtracks & Musicals" to listOf("Film, TV & Stage"),
        // Decades
        "Década de 1950" to listOf("Oldies"),
        "1950s" to listOf("Oldies"),
        "Década de 1960" to listOf("’60s"),
        "Los 60" to listOf("’60s"),
        "1960s" to listOf("’60s"),
        "Década de 1970" to listOf("’70s"),
        "Los 70" to listOf("’70s"),
        "1970s" to listOf("’70s"),
        "Década de 1980" to listOf("’80s"),
        "Los 80" to listOf("’80s"),
        "1980s" to listOf("’80s"),
        "Década de 1990" to listOf("’90s"),
        "Los 90" to listOf("’90s"),
        "1990s" to listOf("’90s"),
        "Década de 2000" to listOf("2000s"),
        "Los 2000" to listOf("2000s"),
        "Década de 2010" to listOf("2010s"),
        "Los 2010" to listOf("2010s"),
        // Moods and moments
        "Concentración" to listOf("Focus"),
        "Dormir" to listOf("Sleep"),
        "Ejercicio" to listOf("Fitness"),
        "Workout" to listOf("Fitness"),
        "Energía" to listOf("Motivation"),
        "Energy boosters" to listOf("Motivation"),
        "Fiesta" to listOf("Party"),
        "Navidad" to listOf("Christmas", "Holiday"),
        "Christmas" to listOf("Christmas", "Holiday"),
        "Para el camino" to listOf("Commuting"),
        "Commute" to listOf("Commuting"),
        "Para sentirse bien" to listOf("Feel Good"),
        "Relax" to listOf("Chill"),
        "Relajación" to listOf("Chill"),
        "Romance" to listOf("Love"),
        "Romántica" to listOf("Love"),
        "Tristeza" to listOf("Feeling Blue"),
        "Sad" to listOf("Feeling Blue"),
        "Desamor" to listOf("Heartbreak"),
    ).associate { (youtube, apple) -> normalize(youtube) to apple.map(::normalize) }

    /**
     * The artwork of the YouTube tile [label] among [apple] (Apple's English name, [normalize]d → artwork URL): the table's names in
     * order, then the same name («Jazz», «Pop», «Gaming»); null = Apple has none, the caller tries the tile's own page.
     */
    fun appleMatch(label: String, apple: Map<String, String>): String? {
        val key = normalize(label)
        if (key.isEmpty()) return null
        return TABLE[key]?.firstNotNullOfOrNull { apple[it] } ?: apple[key]
    }
}
