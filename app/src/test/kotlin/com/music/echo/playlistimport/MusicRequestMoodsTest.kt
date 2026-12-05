package iad1tya.echo.music.playlistimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dueño (2026-09-17): usar el catálogo propio de YouTube Music, donde la categoría ES la prueba.
 * Lo que hay que resolver: sus palabras no coinciden con los nombres de las categorías.
 */
class MusicRequestMoodsTest {

    // Nombres reales del catálogo, en español, como le llegan a él.
    private val catalogo = listOf(
        "Años 50", "Años 60", "Años 70", "Años 80", "Años 90",
        "Concentración", "Entrenamiento", "Fiesta", "Relajación", "Romance", "Viaje", "Sentirse bien",
    )

    private fun pick(prompt: String): Int? =
        MusicRequestMoods.pickCategory(catalogo, prompt, MusicRequestQuery.build(prompt))

    @Test
    fun `a decade request lands on its decade category`() {
        assertEquals(catalogo.indexOf("Años 80"), pick("música de los 80s"))
        assertEquals(catalogo.indexOf("Años 90"), pick("lo mejor de los noventa"))
    }

    @Test
    fun `studying lands on Concentracion even though the words do not match`() {
        assertEquals(catalogo.indexOf("Concentración"), pick("música para estudiar"))
        assertEquals(catalogo.indexOf("Concentración"), pick("algo para concentrarme"))
    }

    @Test
    fun `the gym lands on Entrenamiento`() {
        assertEquals(catalogo.indexOf("Entrenamiento"), pick("música para el gimnasio"))
        assertEquals(catalogo.indexOf("Entrenamiento"), pick("algo para correr"))
    }

    @Test
    fun `a party lands on Fiesta and sleep on Relajacion`() {
        assertEquals(catalogo.indexOf("Fiesta"), pick("música para la fiesta"))
        assertEquals(catalogo.indexOf("Relajación"), pick("música para dormir"))
    }

    @Test
    fun `a decade wins over the moment`() {
        // Comprobable manda sobre interpretable.
        assertEquals(catalogo.indexOf("Años 80"), pick("música de los 80 para el gimnasio"))
    }

    /**
     * Ronda 9 (dueño): "reggae de los 90" traía "Éxitos de los 90" genéricos — la rama de década
     * ignoraba el género por completo. Ahora, si además hay un género reconocido, la categoría tiene
     * que demostrar los dos a la vez, igual que ya exigía la otra rama para género+tema.
     */
    @Test
    fun `a decade plus genre request needs a category that proves both`() {
        val soloDecada = listOf("Años 90", "Reggaetón", "Salsa")
        val prompt = "reggae de los 90"
        assertNull(MusicRequestMoods.pickCategory(soloDecada, prompt, MusicRequestQuery.build(prompt)))

        val conAmbos = listOf("Años 90", "Reggae de los 90", "Salsa")
        assertEquals(
            conAmbos.indexOf("Reggae de los 90"),
            MusicRequestMoods.pickCategory(conAmbos, prompt, MusicRequestQuery.build(prompt)),
        )
    }

    @Test
    fun `a decade without a genre still ignores the moment, unaffected by the genre fix`() {
        assertEquals(catalogo.indexOf("Años 80"), pick("música de los 80 para el gimnasio"))
    }

    @Test
    fun `a decade the catalogue does not have picks nothing`() {
        // No se cae a otra categoría: daría una lista de otra cosa. Sin categoría, se busca.
        val sinDecadas = listOf("Concentración", "Fiesta")
        val prompt = "música de los 80s"
        assertNull(MusicRequestMoods.pickCategory(sinDecadas, prompt, MusicRequestQuery.build(prompt)))
    }

    @Test
    fun `a request with no clear family picks nothing`() {
        assertNull(pick("salsa de Puerto Rico"))
        assertNull(pick("canciones de Bad Bunny"))
    }

    @Test
    fun `an empty catalogue is handled`() {
        val prompt = "música para estudiar"
        assertNull(MusicRequestMoods.pickCategory(emptyList(), prompt, MusicRequestQuery.build(prompt)))
    }

    /**
     * Ronda 7 (dueño): "si pongo reggaetón me pone canciones que llevan el nombre de reggaetón en el
     * título — es una búsqueda estúpida". Un género suelto ahora también cae en su propia categoría.
     */
    @Test
    fun `a genre lands on its own category`() {
        val withGenres = listOf("Reggaetón", "Salsa", "Bossa Nova", "Rock")
        val reggaeton = "reggaeton"
        assertEquals(
            withGenres.indexOf("Reggaetón"),
            MusicRequestMoods.pickCategory(withGenres, reggaeton, MusicRequestQuery.build(reggaeton)),
        )
        val bossanova = "bossanova"
        assertEquals(
            withGenres.indexOf("Bossa Nova"),
            MusicRequestMoods.pickCategory(withGenres, bossanova, MusicRequestQuery.build(bossanova)),
        )
    }

    /**
     * Ronda 9 (dueño): "bachata cristiana" caía en la categoría "Bachata" a secas — ahora tiene que
     * demostrar género Y tema a la vez, o no elige categoría (la escalera sigue por la búsqueda).
     */
    @Test
    fun `a genre plus theme request needs a category that proves both`() {
        val soloGenero = listOf("Bachata", "Salsa", "Rock")
        val prompt = "bachata cristiana"
        assertNull(MusicRequestMoods.pickCategory(soloGenero, prompt, MusicRequestQuery.build(prompt)))

        val conAmbos = listOf("Bachata", "Bachata Cristiana", "Salsa")
        assertEquals(
            conAmbos.indexOf("Bachata Cristiana"),
            MusicRequestMoods.pickCategory(conAmbos, prompt, MusicRequestQuery.build(prompt)),
        )
    }

    /**
     * Ronda 9 (dueño): "reggae cristiano" ponía artistas que no son cristianos — [requiresChristianContent]
     * / [looksChristian] son el filtro duro que aplica el generador a canciones sueltas sin verificar
     * (ver AiPlaylistGenerator). Solo se activa cuando la petición lo menciona explícitamente.
     */
    @Test
    fun `christian content detection only fires when the word is actually requested`() {
        assertTrue(MusicRequestMoods.requiresChristianContent("reggae cristiano"))
        assertTrue(MusicRequestMoods.requiresChristianContent("trap cristiano en ingles"))
        assertTrue(MusicRequestMoods.requiresChristianContent("gospel music"))
        assertFalse(MusicRequestMoods.requiresChristianContent("reggae"))
        assertFalse(MusicRequestMoods.requiresChristianContent("bachata romantica"))
    }

    @Test
    fun `looksChristian matches the recognizable signal words`() {
        assertTrue(MusicRequestMoods.looksChristian("Reggae Cristiano Mix"))
        assertTrue(MusicRequestMoods.looksChristian("Grupo Alabanza y Adoracion"))
        assertFalse(MusicRequestMoods.looksChristian("Bad Bunny"))
        assertFalse(MusicRequestMoods.looksChristian("Reggae Romantico"))
    }

    /** Owner (2026-12-05, «pedir música sin IA»): «salsa para bailar» answered plain salsa; the moment has to be proven too. */
    @Test
    fun `the moment named beside a style gives the words a list title can prove it with`() {
        val words = MusicRequestMoods.momentWords("salsa para bailar")
        assertEquals("bailar", words.first())
        assertTrue(words.containsAll(listOf("baile", "fiesta", "party", "dance")))
        fun proves(title: String) = MusicRequestIntent.playlistMatches(title, "salsa", christian = false, qualifierGroups = listOf(words))
        assertTrue(proves("Salsa Para Bailar 2024"))
        assertTrue(proves("Salsa Party Mix"))
        assertFalse(proves("Salsa Romántica"))
        assertTrue(MusicRequestMoods.momentWords("salsa").isEmpty())
    }

    @Test
    fun `english catalogue names work too`() {
        val english = listOf("80s", "Focus", "Workout", "Party", "Sleep")
        val prompt = "música para estudiar"
        assertEquals(1, MusicRequestMoods.pickCategory(english, prompt, MusicRequestQuery.build(prompt)))
        assertTrue(MusicRequestMoods.conceptsFor(prompt, MusicRequestQuery.build(prompt)).isNotEmpty())
    }
}
