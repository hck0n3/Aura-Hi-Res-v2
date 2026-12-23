package iad1tya.echo.music.playlistimport

import java.time.Year

/**
 * Owner 2026-12-18 («quiero la mejor experiencia en esa sección»): the request is written the way people write, before any
 * reader looks at it. Chat abbreviations become words («q» → «que», «xq» → «porque», «pa» → «para», «tmb» → «también»), a
 * quantity in words becomes a number when a length or a count follows it («una hora de salsa» → «1 hora», «media hora» → «30
 * minutos», «veinte canciones» → «20 canciones»), and «este año» / «el año pasado» become the year. Nothing else is touched:
 * a number word before anything else stays as written («Una Lady Como Tú», «Dos Oruguitas»). Pure.
 */
object MusicRequestWords {

    private const val L = """(?<![\p{L}\p{N}'’-])"""
    private const val R = """(?![\p{L}\p{N}'’.-])"""

    private val ABBREVIATIONS = listOf(
        "q" to "que", "xq" to "porque", "pq" to "porque", "porq" to "porque", "xk" to "porque",
        "pa" to "para", "tmb" to "también", "tb" to "también", "xfa" to "por favor", "plis" to "por favor", "pls" to "please",
    // Lowercase only: «Pa Salieu», «Q Lazzarus» are names; «k» is never touched («k pop», «K Camp»).
    ).map { (short, word) -> Regex("$L$short$R") to word }

    private val UNITS = mapOf(
        "un" to 1, "una" to 1, "uno" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5, "seis" to 6, "siete" to 7,
        "ocho" to 8, "nueve" to 9, "diez" to 10, "once" to 11, "doce" to 12, "trece" to 13, "catorce" to 14, "quince" to 15,
        "dieciseis" to 16, "dieciséis" to 16, "diecisiete" to 17, "dieciocho" to 18, "diecinueve" to 19, "veinte" to 20,
        "veintiuno" to 21, "veintiuna" to 21, "veintidos" to 22, "veintidós" to 22, "veintitres" to 23, "veintitrés" to 23,
        "veinticuatro" to 24, "veinticinco" to 25, "veintiseis" to 26, "veintiséis" to 26, "veintisiete" to 27,
        "veintiocho" to 28, "veintinueve" to 29, "treinta" to 30, "cuarenta" to 40, "cincuenta" to 50, "sesenta" to 60,
        "setenta" to 70, "ochenta" to 80, "noventa" to 90, "cien" to 100,
        "a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
        "eight" to 8, "nine" to 9, "ten" to 10, "fifteen" to 15, "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
        "hundred" to 100,
    )
    private const val NOUNS = "canciones|cancion|canción|temas|tema|minutos|minuto|horas|hora|songs|song|tracks|minutes|hours|hour"
    private val NUMBER_WORDS = UNITS.keys.sortedByDescending { it.length }.joinToString("|")
    /** «treinta y cinco canciones», «veinte canciones», «una hora», «two hours». */
    private val COUNTED = Regex(
        "$L($NUMBER_WORDS)(?:\\s+y\\s+(un|una|uno|dos|tres|cuatro|cinco|seis|siete|ocho|nueve))?\\s+($NOUNS)$R",
        RegexOption.IGNORE_CASE,
    )
    private val HOUR_AND_HALF = Regex("$L(una\\s+)?hora\\s+y\\s+media$R", RegexOption.IGNORE_CASE)
    private val HALF_HOUR = Regex("${L}media\\s+hora$R", RegexOption.IGNORE_CASE)
    private val COUPLE_OF_HOURS = Regex("${L}un\\s+par\\s+de\\s+horas$R", RegexOption.IGNORE_CASE)
    private val THIS_YEAR = Regex("$L(?:de\\s+|del\\s+)?(?:este\\s+a[ñn]o|this\\s+year)$R", RegexOption.IGNORE_CASE)
    private val LAST_YEAR = Regex("$L(?:de\\s+|del\\s+)?(?:el\\s+)?(?:a[ñn]o\\s+pasado|last\\s+year)$R", RegexOption.IGNORE_CASE)

    fun normalize(prompt: String, currentYear: Int = Year.now().value): String {
        var s = prompt
        for ((re, word) in ABBREVIATIONS) s = re.replace(s, word)
        // Owner 2026-12-23: «voleros», «regeton», «vachata» are read as the words they are meant to be.
        s = MusicRequestSpelling.correct(s)
        s = HOUR_AND_HALF.replace(s, "90 minutos")
        s = HALF_HOUR.replace(s, "30 minutos")
        s = COUPLE_OF_HOURS.replace(s, "2 horas")
        s = COUNTED.replace(s) { m ->
            val tens = UNITS[m.groupValues[1].lowercase()] ?: return@replace m.value
            val unit = m.groupValues[2].takeIf { it.isNotEmpty() }?.let { UNITS[it.lowercase()] } ?: 0
            // «a song», «una canción»: one song is no list; only a length of time («una hora») or two and up.
            val n = tens + unit
            val noun = m.groupValues[3]
            if (n == 1 && !noun.lowercase().startsWith("hor") && !noun.lowercase().startsWith("hour")) m.value else "$n $noun"
        }
        s = THIS_YEAR.replace(s, "de $currentYear")
        s = LAST_YEAR.replace(s, "de ${currentYear - 1}")
        return s
    }
}
