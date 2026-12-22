package iad1tya.echo.music.lyrics

import java.util.Locale

/**
 * Whether a lyric is already in Spanish, so the automatic translation leaves it alone. Portuguese, Galician, Catalan, French or
 * Italian share many short words with Spanish («de», «que», «me», «no», «un»), so counting Spanish words alone took their songs
 * for Spanish and never translated them: a lyric is Spanish only when its Spanish words also outnumber (or, with more proof, match) those of every other
 * language below, and enough of them are words of its own ([WEAK_SPANISH_WORDS] are also heard in Polish, Croatian, Swahili or
 * romanized Japanese). Repeated lines and words («na na na», choruses) count once. Pure, for the JVM test.
 */
internal fun lyricsLookSpanish(lines: List<String>): Boolean {
    val normalized = lines.map { it.trim().lowercase(Locale.ROOT).replace('’', '\'') }
    if (normalized.sumOf { WORD.findAll(it).count() } < MIN_WORDS) return false
    val letters = normalized.sumOf { line -> line.count { it.isLetter() } }
    val nonLatin = normalized.sumOf { line -> line.count { it.isLetter() && it > LAST_LATIN_LETTER } }
    if (nonLatin * 2 > letters) return false
    val all = normalized.distinct().flatMap { line -> WORD.findAll(line).map { it.value } }
    val words = all.filterIndexed { index, word -> index == 0 || all[index - 1] != word }
    val spanish = words.count { it isIn SPANISH_WORDS }
    if (spanish < words.size * MIN_SPANISH_SHARE) return false
    val own = words.count { it isIn SPANISH_WORDS && it !in WEAK_SPANISH_WORDS }
    if (own < words.size * MIN_OWN_SPANISH_SHARE) return false
    val rival = OTHER_LANGUAGES_WORDS.maxOf { language -> words.count { it isIn language } }
    // A tie («el», «la», «de», «en», «es», «un» are Catalan too) is Spanish only with twice the words of its own.
    return spanish > rival || (spanish == rival && own >= words.size * MIN_OWN_SPANISH_SHARE * 2)
}

private const val MIN_WORDS = 8
private const val MIN_SPANISH_SHARE = 0.12
private const val MIN_OWN_SPANISH_SHARE = 0.05
private const val LAST_LATIN_LETTER = '\u024F'
private val WORD = Regex("\\p{L}+(?:'\\p{L}+)*")

/**
 * [translated] as the lyrics show it under [original]: null when it says the same (a line already in the target language inside
 * a song in another one, «oh oh oh», a name), so no line is repeated under itself.
 */
internal fun visibleTranslation(original: String, translated: String): String? {
    fun letters(text: String) = text.filter { it.isLetterOrDigit() }.lowercase(Locale.ROOT)
    return translated.takeIf { letters(it) != letters(original) }
}

/** The word itself, or what comes before its apostrophe («l'amour» → «l»). */
private infix fun String.isIn(language: Set<String>): Boolean =
    this in language || ('\'' in this && substringBefore('\'') in language)

private fun words(list: String): Set<String> = list.split(' ').toHashSet()

private val SPANISH_WORDS = words(
    "a o pa to na el la los las de del al que qué y en un una unos es son por para con no se su sus como cómo más " +
        "pero me ya si sí porque cuando todo toda esta está este esto hay fue ser estar tiene tengo soy eres estoy " +
        "estás amor vida corazón siempre nunca solo sólo aquí hoy noche día quiero quieres te mi tu tú yo ella nosotros " +
        "lo le nos muy sin ti mí conmigo contigo voy vas va bien donde nada",
)

private val WEAK_SPANISH_WORDS = words(
    "a o e pa to na no se su me ya si sí te mi tu tú yo lo le ti mí un es en de la al",
)

private val OTHER_LANGUAGES_WORDS = listOf(
    // Portuguese
    words(
        "o a os as de do da dos das no na em um uma que e é são por para pra com não se seu sua como mais mas me já " +
        "porque quando tudo toda todo esta está este isso tem tenho sou estou amor vida coração sempre nunca só aqui " +
        "hoje noite dia quero te meu minha eu ela você nós lhe ao muito sem ti mim comigo contigo vou vai bem onde nada " +
        "foi ser",
    ),
    // Galician
    words(
        "o a os as de do da dos das no na en un unha que e é son por para con non se seu súa como máis mais pero me xa " +
        "porque cando todo toda esta está este isto ten teño estou amor vida corazón sempre nunca só aquí hoxe noite " +
        "día quero te meu miña eu ela ti nós lle ao moi sen min comigo contigo vou vai ben onde nada foi ser",
    ),
    // Italian
    words(
        "il lo la i gli le di del della che e è in un una uno sono per con non si suo sua come più ma mi già se perché " +
        "quando tutto tutta questa questo ha ho sei amore vita cuore sempre mai solo qui oggi notte giorno voglio ti " +
        "mio mia tu io lei noi al alla nel ci molto senza te me vai va bene dove niente era da c'è",
    ),
    // French
    words(
        "le la les l de du des que qui et est en un une on sont par pour avec ne pas n se son sa ses comme plus mais me " +
        "si parce quand tout toute cette ce il elle a ai j'ai suis es amour vie coeur cœur toujours jamais seul ici " +
        "nuit jour veux te mon ma tu je nous au aux dans très sans toi moi va bien où rien c'est y j d c s qu",
    ),
    // Catalan
    words(
        "el la els les l de del al dels que què i en un una és són per amb no es se seu seva com més però em ja si " +
        "perquè quan tot tota aquesta aquest això hi ha sóc soc estic amor vida cor sempre mai només aquí avui nit dia " +
        "vull et meu meva tu jo ella nosaltres ho li ens molt sense mi vaig va bé on res d s n m t",
    ),
    // English
    words(
        "the a an of to and in is are for with not no on at it i you he she we they my your me so but if when all this " +
        "that was be have i'm it's don't love life heart always never only here night day want do what just know can " +
        "will up like got there from out",
    ),
    // Romanian
    words(
        "și în de la pe cu nu un o este e sunt că să mai dar mă te se ce când tot inima dragoste viața noapte eu tu el " +
        "ea noi al a ai am din pentru care",
    ),
)
