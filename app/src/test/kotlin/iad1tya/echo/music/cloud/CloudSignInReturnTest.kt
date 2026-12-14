package iad1tya.echo.music.cloud

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1211 (owner 2026-12-14: «me salió "SUCCESS ALL DONE PLEASE GO BACK TO RCLONE" … en una pantalla llana y no
 * pasó de allí»). After the provider's consent the browser showed rclone's own page and nothing brought Aura back.
 */
class CloudSignInReturnTest {
    private val texts = CloudLoginReturnPage.Texts(
        doneTitle = "Sesión iniciada",
        doneBody = "Vuelve a Aura para terminar de conectar tu cuenta.",
        failedTitle = "No se pudo iniciar sesión",
        failedBody = "Vuelve a Aura para ver qué pasó e intentarlo de nuevo.",
        back = "Volver a Aura",
    )

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `the page is one line of html whose only template code is the OK switch`() {
        val page = CloudLoginReturnPage.template(texts, "es-ES")
        assertFalse("rclone refuses a parameter with a line break", page.contains('\n') || page.contains('\r'))
        val actions = Regex("""\{\{.*?\}\}""").findAll(page).map { it.value }.toList()
        assertEquals(listOf("{{ if .OK }}", "{{ else }}", "{{ end }}", "{{ if .OK }}", "{{ end }}"), actions)
        assertEquals("no stray delimiter", actions.size, Regex("""\{\{""").findAll(page).count())
        assertEquals(actions.size, Regex("""\}\}""").findAll(page).count())
        assertTrue(page.startsWith("<!DOCTYPE html><html lang=\"es-ES\">"))
        assertTrue(page.contains("<h1>Sesión iniciada</h1>") && page.contains("<h1>No se pudo iniciar sesión</h1>"))
        assertTrue("the button brings Aura back", page.contains("<a href=\"echomusic://cloud-signin\">Volver a Aura</a>"))
        // Only a sign-in that went through moves on by itself; a failed one waits for the button.
        assertTrue(page.contains("{{ if .OK }}<script>location.href=\"echomusic://cloud-signin\"</script>{{ end }}"))
        assertFalse("never names the tool", page.contains("rclone", ignoreCase = true))
        assertFalse("never rclone's error details", page.contains(".Name") || page.contains(".Description") || page.contains(".Code"))
    }

    @Test
    fun `texts cannot break the page or become template code`() {
        val hostile = CloudLoginReturnPage.Texts("{{ .Code }}", "<script>x</script>", "a\nb\rc", "\"q\" & 'a'", "}}{{")
        val page = CloudLoginReturnPage.template(hostile, "en\"><script>")
        assertEquals(5, Regex("""\{\{""").findAll(page).count())
        assertFalse(page.contains("<script>x") || page.contains('\n') || page.contains('\r'))
        assertTrue(page.contains("&#123;&#123; .Code &#125;&#125;"))
        assertTrue(page.contains("&quot;q&quot; &amp; &#39;a&#39;"))
        assertTrue("the language tag keeps letters, digits and hyphens only", page.startsWith("<!DOCTYPE html><html lang=\"enscript\">"))
        assertTrue(CloudLoginReturnPage.template(texts, "").startsWith("<!DOCTYPE html><html lang=\"en\">"))
    }

    @Test
    fun `rclone reads the page from its own parameter`() {
        assertEquals("config_template", CloudLoginReturnPage.PARAMETER)
        assertEquals("echomusic://cloud-signin", CloudLoginReturnPage.RETURN_URL)
    }

    @Test
    fun `the sign-in hands rclone the page, and Aura answers its button`() {
        val repo = main("cloud/CloudRepository.kt")
        assertTrue(repo.contains("val parameters = CloudLoginPolicy.createParameters(provider) + (CloudLoginReturnPage.PARAMETER to returnPage())"))
        for (s in listOf("cloud_return_done_title", "cloud_return_done_body", "cloud_return_failed_title", "cloud_return_failed_body", "cloud_return_back")) {
            assertTrue(s, repo.contains("context.getString(R.string.$s)"))
            for (dir in listOf("values", "values-es")) {
                val xml = File(root, "app/src/main/res/$dir/strings.xml").readText()
                val text = Regex("""<string name="$s">([^<]*)</string>""").find(xml)?.groupValues?.get(1)
                assertTrue("$s in $dir", !text.isNullOrBlank() && !text.contains("rclone", ignoreCase = true))
            }
        }
        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        val filter = manifest.substringAfter("<!-- Row 1211:").substringBefore("</intent-filter>")
        for (line in listOf(
            "<action android:name=\"android.intent.action.VIEW\" />",
            "<category android:name=\"android.intent.category.BROWSABLE\" />",
            "<data android:scheme=\"echomusic\" />",
            "<data android:host=\"cloud-signin\" />",
        )) assertTrue(line, filter.contains(line))
        assertTrue("singleTask: the browser tab above Aura closes", manifest.substringAfter("android:name=\".MainActivity\"").substringBefore(">").contains("android:launchMode=\"singleTask\""))
        val activity = main("MainActivity.kt")
        val deepLink = activity.substringAfter("private fun handleDeepLinkIntent(")
        // Spelled out there: MainActivity never names the cloud package (CloudDaemonLifecycleTest); the same words as the page's link.
        assertEquals("echomusic://cloud-signin", CloudLoginReturnPage.RETURN_URL)
        val branch = deepLink.indexOf("if (uri.scheme == \"echomusic\" && uri.host.equals(\"cloud-signin\", ignoreCase = true)) {")
        assertTrue(branch > 0)
        assertTrue("handled before any other echomusic link or the room code", branch < deepLink.indexOf("uri.host.equals(\"pair\""))
        assertTrue(deepLink.substring(branch).substringBefore("return").contains("navController.navigateToReentryTarget(\"settings/cloud\")"))
    }

    @Test
    fun `a sign-in finished while Aura was held still is not thrown away as too slow`() {
        val wait = main("cloud/CloudRepository.kt").substringAfter("private suspend fun awaitJob(").substringBefore("\n    /** Row 1211: the page")
        val loopEnd = wait.indexOf("delay(CloudLoginPolicy.POLL_MS)\n        }")
        val lastLook = wait.indexOf("var last = RcResponses.jobStatus(client.call(RcRequests.jobStatus(jobId)))")
        assertTrue(loopEnd > 0 && lastLook > loopEnd)
        assertTrue(wait.indexOf("if (last.finished) return last") in lastLook until wait.indexOf("on(CloudLoginEvent.Timeout)"))
        // Review of row 1211: the late looks go on for a bounded grace counted from the first late look (not from the
        // deadline, which may be an hour behind after Android held the app still), longer only while the code is traded.
        val grace = wait.substring(lastLook, wait.indexOf("if (last.finished) return last"))
        assertTrue(wait.indexOf("val lateStart = System.currentTimeMillis()") in loopEnd until lastLook)
        assertTrue(grace.contains("while (!last.finished && CloudLoginPolicy.keepWaitingAfterDeadline(\n                System.currentTimeMillis() - lateStart,"))
        assertTrue(grace.contains("codeReceived = pageShown && !RcResponses.oauthStatus(client.call(RcRequests.oauthStatus())).running,"))
        assertTrue(grace.contains("delay(CloudLoginPolicy.POLL_MS)"))
        assertTrue(grace.contains("currentCoroutineContext().ensureActive()"))
    }

    @Test
    fun `the grace after the deadline is short, and longer only while rclone trades the code for the token`() {
        assertTrue(CloudLoginPolicy.keepWaitingAfterDeadline(0, codeReceived = false))
        assertTrue("a few more looks", CloudLoginPolicy.LATE_GRACE_MS >= 2 * CloudLoginPolicy.POLL_MS)
        assertFalse(CloudLoginPolicy.keepWaitingAfterDeadline(CloudLoginPolicy.LATE_GRACE_MS, codeReceived = false))
        assertTrue(CloudLoginPolicy.keepWaitingAfterDeadline(CloudLoginPolicy.LATE_GRACE_MS, codeReceived = true))
        assertFalse("never unbounded", CloudLoginPolicy.keepWaitingAfterDeadline(CloudLoginPolicy.EXCHANGE_GRACE_MS, codeReceived = true))
        assertTrue(CloudLoginPolicy.EXCHANGE_GRACE_MS in CloudLoginPolicy.LATE_GRACE_MS..60_000L)
    }
}
