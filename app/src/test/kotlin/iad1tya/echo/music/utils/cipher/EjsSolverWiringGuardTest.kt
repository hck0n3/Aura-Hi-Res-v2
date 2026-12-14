package iad1tya.echo.music.utils.cipher

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner log 2026-10-20: age-gated songs were answered OK by the account's clients and then died with
 * «No stream URL … hasCipher=true»: the player had rotated to a hash the app has no entry for and the older cipher path found
 * no signature function. yt-dlp's EJS solver reads the real player and needs no entry, so it solves the signatures; the
 * signatureTimestamp the request carries comes from the same player file. These guards pin the wiring and the shipped assets
 * (the page was exercised in a real Chromium against a structural mock of the player).
 */
class EjsSolverWiringGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun file(path: String) = File(root, path).also { assertTrue("$path se movió", it.isFile) }.readText()

    private val kt = "app/src/main/kotlin/com/music/echo/utils"
    private val assets = "app/src/main/assets/solver"

    @Test
    fun `a signature cipher goes to the EJS solver first and the older path stays as the fallback`() {
        val src = file("$kt/cipher/CipherDeobfuscator.kt")
        val entry = src.substringAfter("suspend fun deobfuscateStreamUrl(").substringBefore("private suspend fun deobfuscateStreamUrlViaCipherWebView")
        assertTrue(entry.contains("EjsNTransformSolver.deobfuscateSignatureCipher(signatureCipher)"))
        assertTrue("el camino anterior sigue de respaldo", entry.contains("return deobfuscateStreamUrlViaCipherWebView(signatureCipher, videoId)"))
    }

    @Test
    fun `the solver answers sig and n from the real player, one at a time, and logs no challenge`() {
        val src = file("$kt/sabr/EjsNTransformSolver.kt")
        assertTrue(src.contains("suspend fun deobfuscateSignatureCipher("))
        assertTrue(src.contains("solve(\"sig\", parts.s)") && src.contains("solve(\"n\", nValue)"))
        assertTrue("sin respuesta no se inventa una URL", src.contains("?: return null"))
        assertTrue("una a la vez", src.contains("solverMutex.withLock"))
        assertTrue("cada respuesta lleva el id de su petición: una tardía no se entrega a la siguiente", src.contains("fun onSolved(id: Int, kind: String, result: String)") && src.contains("takePending(id)?.resumeSafely { it.resume(result) }"))
        assertTrue("un build fallido no se reintenta en cada canción", src.contains("CREATE_FAILURE_BACKOFF_MS"))
        assertTrue("si quien llama cancela, el WebView a medias se cierra", src.contains("catch (e: kotlinx.coroutines.CancellationException) {") && src.contains("created?.let { discard(it) }"))
        assertTrue("el solver se reconstruye cuando el reproductor rota", src.contains("currentHash == existing.playerHash"))
        assertTrue("diagnóstico sin datos del usuario", src.contains("EJS_SOLVE kind=%s status=%s ms=%d hash=%s") && src.contains("EJS_SOLVER ready hash=%s"))
        // The log line carries the kind and the state, never the value or the answer.
        val report = src.substringAfter("fun report(").substringBefore("return solverMutex")
        assertFalse(report.contains("value") || report.contains("answer"))
    }

    @Test
    fun `the signature timestamp of a request is read from the same player the signatures are solved against`() {
        val src = file("$kt/YTPlayerUtils.kt")
        val fn = src.substringAfter("private suspend fun getSignatureTimestampOrNull(").substringBefore("data class StreamUrlResult")
        assertTrue(fn.contains("PlayerJsFetcher.currentSignatureTimestamp()"))
        assertTrue("NewPipe queda de respaldo", fn.contains("NewPipeExtractor.getSignatureTimestamp(videoId)"))
        assertTrue("la memoria del sts sigue al reproductor", src.contains("stsMemoMatchesPlayer()"))
        assertTrue("el log nombra el cliente que sirvió, no siempre el principal", src.contains("(usedAgeRestrictedClient ?: MAIN_CLIENT)).clientName else STREAM_FALLBACK_CLIENTS[clientIndex].clientName"))
    }

    @Test
    fun `the shipped solver assets are the yt-dlp bundle with the page that cannot navigate away`() {
        val lib = file("$assets/yt.solver.lib.js")
        val core = file("$assets/yt.solver.core.js")
        val page = file("$assets/yt.solver.page.html")
        assertTrue(lib.contains("meriyah") && lib.contains("astring") && lib.contains("Unlicense"))
        assertTrue(core.contains("SPDX-License-Identifier: Unlicense"))
        // In a browser, `globalThis.location = …` navigates the page and kills the solver; the patch keeps it a local var.
        assertFalse("el prólogo no puede asignar window.location (la rama sin URL no existe en un WebView)", core.contains("globalThis.location = new URL("))
        assertTrue(core.contains("var location = new URL("))
        assertTrue(page.contains("<script src=\"yt.solver.lib.js\"></script>"))
        assertTrue("la lib se publica como globales antes del core", page.indexOf("Object.assign(globalThis, lib)") in 1 until page.indexOf("yt.solver.core.js"))
        // Row 947: WebViews of Chromium 85-92 lack Object.hasOwn, which the lib's parser calls on every parse; the guarded
        // polyfill must run before any solver script loads.
        assertTrue("polyfill de Object.hasOwn antes de la lib", page.indexOf("if (!Object.hasOwn) Object.hasOwn = function (o, k) { return Object.prototype.hasOwnProperty.call(o, k); };") in 1 until page.indexOf("<script src=\"yt.solver.lib.js\"></script>"))
        assertTrue(page.contains("function solve(id, kind, value)") && page.contains("EjsBridge.onSolved(id, kind, String(r))"))
        assertFalse("los motores viejos sueltos ya no se empaquetan", File(root, "$assets/meriyah.js").exists() || File(root, "$assets/astring.js").exists())
    }

    @Test
    fun `the page loads EJS 0_9 the way yt-dlp does and never lets the prelude assign window location`() {
        val page = file("$assets/yt.solver.page.html")
        val core = file("$assets/yt.solver.core.js")
        val coreTag = page.indexOf("<script src=\"yt.solver.core.js\"></script>")
        // Row 1204: 0.9.0's core asks for its parser through require() and exports jsc.default.
        assertTrue("require() antes del core", page.indexOf("function require(name) {") in 1 until coreTag)
        assertTrue("structuredClone (Chromium 98+) rellenado antes del core", page.indexOf("if (typeof structuredClone !== 'function')") in 1 until coreTag)
        assertTrue(page.contains("var res = jsc.default({type: 'player', player: playerCode, requests: [], output_preprocessed: true});"))
        // The 0.9.0 prelude assigns window.location (a navigation in a WebView): the parser the core gets drops it.
        val shim = page.substring(page.indexOf("function require(name) {"), coreTag)
        assertTrue(shim.contains("if (name !== 'meriyah') return m;") && shim.contains("return !_assignsWindowLocation(s);"))
        assertTrue(page.contains("l.object.property.name === 'window'") && page.contains("l.property.name === 'location'"))
        // The core stays upstream + the one AURA PATCH line (the robot rebuilds it byte for byte); its version is recorded.
        assertTrue(core.contains("var location = new URL(") && !core.contains("globalThis.location = new URL("))
        assertTrue("EJS_VERSION sin salto de línea", Regex("^\\d+\\.\\d+\\.\\d+$").matches(file("$assets/EJS_VERSION")))
        // Every assignment to `location` in the bundled core, wherever it is written: only the three known ones. The
        // patched local var, the `typeof URL === "undefined"` branch (URL always exists in a WebView) and the 0.9.0
        // statement the page's parser drops. A new EJS that writes location another way turns this red.
        val assigns = listOf(
            Regex("""(?<![\w$.])location\s*=(?!=)"""),
            Regex("""\.location\s*=(?!=)"""),
            Regex("""\blocation\s*\.\s*(?:href|hash|search|pathname|host|hostname|protocol|port|origin)\s*=(?!=)"""),
            Regex("""\blocation\s*\.\s*(?:assign|replace|reload)\s*\("""),
            Regex("""\[\s*["']location["']\s*]\s*=(?!=)"""),
        ).flatMap { re -> re.findAll(core).map { core.substring(it.range.first).substringBefore('\n').trim() }.toList() }
        assertTrue(
            "asignaciones a location no previstas en el core: $assigns",
            assigns.sorted() == listOf(
                ".location = globalThis.location;",
                ".location = {",
                "location = new URL(\"https://www.youtube.com/watch?v=yt-dlp-wins\");",
            ),
        )
        assertTrue(core.contains("\nglobalThis.window.location = globalThis.location;\n"))
        assertTrue(core.contains("if (typeof URL === \"undefined\") {\n    globalThis.location = {"))
        val solver = file("$kt/sabr/EjsNTransformSolver.kt")
        assertFalse("la caché preprocesada no reutiliza la de 0.8.0", solver.contains("ejs_pre_080a1_"))
        assertTrue(solver.contains("dir.listFiles { f -> f.name.startsWith(\"ejs_pre_\") }?.forEach { it.delete() }"))
    }
}
