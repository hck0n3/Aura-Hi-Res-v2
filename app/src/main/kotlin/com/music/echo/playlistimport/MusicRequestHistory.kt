package iad1tya.echo.music.playlistimport

import kotlinx.coroutines.launch

/**
 * Ronda 6 del dueño: "pedir música" no tenía forma de repetir una petición ni de pedir otra tanda sin
 * reescribir el texto. Las dos cosas son el mismo problema — un toque que vuelve a mandar exactamente
 * lo que ya se pidió — así que un solo historial cubre ambas: repetir la ÚLTIMA petición ES "otra
 * tanda" (con canciones distintas, gracias al TTL de [MusicRequestRecents]); repetir una ANTERIOR es el
 * historial.
 *
 * Fila 2225 (dueño 2026-12-24, «el historial es acumulativo»): se guarda en el teléfono ([attach]); se borra con la ✕ de
 * cada petición o «Borrar historial», y nunca va al log (AGENTS.md regla 4). Antes era solo de la sesión.
 */
object MusicRequestHistory {
    /**
     * Fila 2225 (dueño 2026-12-24, «el historial de las tarjetas es acumulativo, más tarjetas si hay más historial»): ya no son
     * 6 de la sesión; se guardan en el teléfono ([attach]) hasta este tope, la más vieja sale primero.
     */
    const val MAX_ENTRIES = 30

    private const val FILE_NAME = "music_request_history.txt"
    @Volatile private var file: java.io.File? = null
    @Volatile private var pending: String? = null
    private val ioScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    private val recent = ArrayDeque<String>()

    /**
     * La misma lista, observable: la hoja se queda abierta mientras se quita una entrada, y con la lectura
     * única de antes la entrada quitada seguía en pantalla hasta cerrar y volver a abrir.
     */
    private val _prompts = kotlinx.coroutines.flow.MutableStateFlow<List<String>>(emptyList())
    val prompts: kotlinx.coroutines.flow.StateFlow<List<String>> = _prompts

    /**
     * Fila 2225 (dueño 2026-12-24, «que el historial se vaya guardando en tarjetas con las portadas de lo que pido»): hasta
     * [MAX_COVERS] portadas de lo que sonó con cada petición, por su texto en minúsculas. Aparte de [prompts], que la TV lee igual.
     */
    private val _covers = kotlinx.coroutines.flow.MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val covers: kotlinx.coroutines.flow.StateFlow<Map<String, List<String>>> = _covers

    const val MAX_COVERS = 4

    private fun key(prompt: String) = prompt.trim().lowercase()

    /** Las portadas de [prompt] (después de [record]); una lista vacía no borra las que ya tenía. */
    @Synchronized
    fun recordCovers(prompt: String, urls: List<String>) {
        val k = key(prompt)
        val list = urls.filter { it.isNotBlank() }.distinct().take(MAX_COVERS)
        if (k.isEmpty() || list.isEmpty() || recent.none { key(it) == k }) return
        _covers.value = _covers.value + (k to list)
        save()
    }

    /** Lo que hace falta para deshacer un [remove]: su texto, su puesto y sus portadas. */
    data class Entry(val prompt: String, val index: Int, val covers: List<String>)

    @Synchronized
    fun entry(prompt: String): Entry? {
        val index = recent.indexOfFirst { key(it) == key(prompt) }
        if (index < 0) return null
        return Entry(recent[index], index, _covers.value[key(prompt)].orEmpty())
    }

    /** «Deshacer»: vuelve a poner [entry] en su puesto, si no se volvió a pedir mientras tanto. */
    @Synchronized
    fun restore(entry: Entry) {
        if (recent.any { key(it) == key(entry.prompt) }) return
        recent.add(entry.index.coerceIn(0, recent.size), entry.prompt)
        while (recent.size > MAX_ENTRIES) recent.removeLast()
        _prompts.value = recent.toList()
        if (entry.covers.isNotEmpty() && recent.any { key(it) == key(entry.prompt) }) {
            _covers.value = _covers.value + (key(entry.prompt) to entry.covers)
        }
        pruneCovers()
    }

    /**
     * Carga el historial guardado una vez y, desde entonces, lo guarda tras cada cambio. Una línea por petición: el texto y sus
     * portadas separados por tabuladores. Nunca va al log.
     */
    fun attach(context: android.content.Context) {
        if (file != null) return
        val f = java.io.File(iad1tya.echo.music.utils.GuestProfile.dir(context.applicationContext.filesDir), FILE_NAME)
        synchronized(this) {
            if (file != null) return
            val saved = runCatching { if (f.isFile) f.readLines() else emptyList() }.getOrDefault(emptyList())
                .mapNotNull { line -> line.split('\t').takeIf { it.first().isNotBlank() } }
            // Lo pedido en esta sesión antes de cargar va delante de lo guardado.
            val covers = _covers.value.toMutableMap()
            for (parts in saved) {
                val prompt = parts.first().trim()
                if (recent.any { key(it) == key(prompt) } || recent.size >= MAX_ENTRIES) continue
                recent.addLast(prompt)
                parts.drop(1).filter { it.isNotBlank() }.take(MAX_COVERS).takeIf { it.isNotEmpty() }?.let { covers[key(prompt)] = it }
            }
            _prompts.value = recent.toList()
            _covers.value = covers
            file = f
            // What was asked before it loaded is saved now, not only at the next change.
            save()
        }
    }

    private fun save() {
        val f = file ?: return
        val text = recent.joinToString("\n") { prompt ->
            (listOf(prompt.replace(Regex("""[\t\r\n]+"""), " ")) + _covers.value[key(prompt)].orEmpty()).joinToString("\t")
        }
        pending = text
        // Each write takes the newest text, so an older one that runs late never wins; a temporary file renamed over the old
        // one, so a write cut short never empties the history.
        ioScope.launch {
            synchronized(f) {
                pending?.let { text ->
                    runCatching {
                        val tmp = java.io.File(f.parentFile, f.name + ".tmp")
                        tmp.writeText(text)
                        if (!tmp.renameTo(f)) { f.writeText(text); tmp.delete() }
                    }
                }
            }
        }
    }

    private fun pruneCovers() {
        val keep = recent.map(::key).toSet()
        if (_covers.value.keys.any { it !in keep }) _covers.value = _covers.value.filterKeys { it in keep }
        save()
    }

    /** Registra una petición que sí produjo resultado. Sin duplicados: repetir una mueve al frente. */
    @Synchronized
    fun record(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isBlank()) return
        recent.removeAll { it.equals(trimmed, ignoreCase = true) }
        recent.addFirst(trimmed)
        while (recent.size > MAX_ENTRIES) recent.removeLast()
        _prompts.value = recent.toList()
        pruneCovers()
    }

    /**
     * Quita UNA petición del historial (dueño, 2026-10-18: que se pueda eliminar del historial una petición ya
     * completada, de manera independiente). No toca las demás ni lo que ya suena.
     */
    @Synchronized
    fun remove(prompt: String) {
        if (recent.removeAll { it.equals(prompt.trim(), ignoreCase = true) }) {
            _prompts.value = recent.toList()
            pruneCovers()
        }
    }

    /** Borra todo el historial. */
    @Synchronized
    fun clear() {
        recent.clear()
        _prompts.value = emptyList()
        _covers.value = emptyMap()
        save()
    }

    /** Las peticiones recientes, más nueva primero. */
    @Synchronized
    fun recentPrompts(): List<String> = recent.toList()
}
