package iad1tya.echo.music.cloud

import iad1tya.echo.music.cloud.CloudProvider.DROPBOX
import iad1tya.echo.music.cloud.CloudProvider.ONEDRIVE
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1234 (owner's log, 2.0.72-beta19: «OneDrive sign-in question not answered (null, asked=1)» then «sign-in
 * failed (OTHER)»). rclone v1.76.0 `BackendConfig` (fs/backend_config.go) only hands back a step with a State and no Option
 * when it carries an Error; its own config loop (fs/config/ui.go) shows the Error and calls again with that State and the
 * step's Result. Aura used to stop there with OTHER. The fixtures are shaped like the rc answers of v1.76.0 (rc.Reshape of
 * fs.ConfigOut: «State», «Option», «Error», «Result»; Option with its generated DefaultStr/ValueStr/Type).
 */
class CloudSignInStepsTest {
    private val driveQuestion = JSONObject(
        """{"State":"driveid_final","Option":{"Name":"config_driveid","FieldName":"","Help":"Select drive you want to use",
        "Default":"b!me","Value":null,"Examples":[{"Value":"b!me","Help":"OneDrive (personal)"}],"ShortOpt":"","Hide":0,
        "Required":true,"IsPassword":false,"NoPrefix":false,"Advanced":false,"Exclusive":false,"Sensitive":false,
        "DefaultStr":"b!me","ValueStr":"","Type":"string"},"Error":"","Result":""}""",
    )

    /** onedrive.go:801, `ConfigError("choose_type", "Failed to query root for drive %q: %v")`, with lib/rest's error text. */
    private val rootRefused = JSONObject(
        """{"State":"choose_type","Option":null,"Error":"Failed to query root for drive \"b!me\": HTTP error 400 (400 Bad Request) returned body: \"{\\\"error\\\":{\\\"code\\\":\\\"invalidRequest\\\",\\\"message\\\":\\\"ObjectHandle is Invalid\\\"}}\"","Result":""}""",
    )

    private val finished = JSONObject("""{"State":"","Option":null,"Error":"","Result":""}""")

    @Test
    fun `a step with no question is read with its error and its result`() {
        val out = RcResponses.configOut(rootRefused)
        assertEquals("choose_type", out.state)
        assertNull(out.question)
        assertTrue(out.error.startsWith("Failed to query root for drive"))
        assertEquals("", out.result)
        assertEquals("next", RcResponses.configOut(JSONObject("""{"State":"x","Option":null,"Error":"e","Result":"next"}""")).result)
        assertEquals("", RcResponses.configOut(null).result)
        val asked = RcResponses.configOut(driveQuestion)
        assertEquals("config_driveid", asked.question!!.name)
        assertEquals(listOf("b!me" to "OneDrive (personal)"), asked.question.examples)
    }

    @Test
    fun `a step with no question goes on with its own result, as rclone's own loop does`() {
        assertEquals("", CloudLoginPolicy.reply(ONEDRIVE, RcResponses.configOut(rootRefused)))
        assertEquals("next", CloudLoginPolicy.reply(DROPBOX, RcResponses.ConfigOut("s", null, "e", "next")))
        assertEquals("b!me", CloudLoginPolicy.reply(ONEDRIVE, RcResponses.configOut(driveQuestion)))
        assertNull(
            "a question Aura cannot answer still fails",
            CloudLoginPolicy.reply(ONEDRIVE, RcResponses.ConfigOut("url_end", RcResponses.ConfigQuestion("config_site_url", emptyList()), "")),
        )
        // ConfigError("driveid", …) leads to a typed drive id, which Aura never invents.
        assertNull(CloudLoginPolicy.reply(ONEDRIVE, RcResponses.ConfigOut("driveid_end", RcResponses.ConfigQuestion("config_driveid_fixed", emptyList()), "")))
    }

    @Test
    fun `only the HTTP status of rclone's error is ever logged, and the error sets the reason`() {
        val text = RcResponses.configOut(rootRefused).error
        assertEquals(400, CloudLoginPolicy.httpStatusOf(text))
        assertEquals(403, CloudLoginPolicy.httpStatusOf("Failed to query available drives: HTTP error 403 (403 Forbidden) returned body: \"…\""))
        assertEquals(-1, CloudLoginPolicy.httpStatusOf("No drives found"))
        assertEquals(CloudFailure.RECONNECT, CloudLoginPolicy.classify("Failed to query root for drive \"b!me\": HTTP error 401 (401 Unauthorized)"))
        assertEquals(CloudFailure.OTHER, CloudLoginPolicy.classify(text))
    }

    /** The loop of [CloudRepository] over OneDrive's real steps (fs/backend_config.go + backend/onedrive/onedrive.go). */
    private fun run(steps: List<JSONObject>): Pair<Int, Boolean> {
        var i = 0
        var out = RcResponses.configOut(steps[i])
        var asked = 0
        while (out.state.isNotEmpty()) {
            val answer = CloudLoginPolicy.reply(ONEDRIVE, out)
            if (answer == null || ++asked > CloudLoginPolicy.MAX_QUESTIONS) return asked to false
            out = RcResponses.configOut(steps[++i])
        }
        return asked to true
    }

    @Test
    fun `OneDrive's steps end, and a drive that keeps failing stops within the bound`() {
        assertEquals("drive chosen, root answers, config_drive_ok from the parameters", 1 to true, run(listOf(driveQuestion, finished)))
        assertEquals("one refusal, then the drive answers", 3 to true, run(listOf(driveQuestion, rootRefused, driveQuestion, finished)))
        val forever = List(20) { if (it % 2 == 0) driveQuestion else rootRefused }
        assertEquals(CloudLoginPolicy.MAX_QUESTIONS + 1 to false, run(forever))
        // The parameters answer every other OneDrive question of v1.76.0 inside rclone (choices).
        val od = CloudLoginPolicy.createParameters(ONEDRIVE)
        for (name in listOf("config_is_local", "config_type", "config_drive_ok")) assertTrue(name, od.containsKey(name))
    }

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    @Test
    fun `the sign-in loop goes on past a step with no question, bounded, and fails with rclone's reason`() {
        val repo = File(root, "app/src/main/kotlin/com/music/echo/cloud/CloudRepository.kt").readText()
        val loop = repo.substringAfter("var out = RcResponses.configOut(job.output)").substringBefore("// The token works")
        listOf(
            "var failure = CloudFailure.OTHER",
            "while (out.state.isNotEmpty()) {",
            "failure = CloudLoginPolicy.classify(out.error)",
            "val status = CloudLoginPolicy.httpStatusOf(out.error)",
            "Timber.tag(TAG).w(\"cloud: %s sign-in step reported a problem (%s, http=%d)\", provider.label, failure, status)",
            "val answer = CloudLoginPolicy.reply(provider, out)",
            "if (answer == null || ++asked > CloudLoginPolicy.MAX_QUESTIONS) {",
            "return on(CloudLoginEvent.Fail(failure))",
            "out = RcResponses.configOut(client.call(RcRequests.continueConfig(provider.remoteName, out.state, answer, parameters)))",
        ).forEach { assertTrue(it, loop.contains(it)) }
        assertFalse("the question alone no longer decides", loop.contains("question?.let { CloudLoginPolicy.answer(provider, it) }"))
        val protocol = File(root, "app/src/main/kotlin/com/music/echo/cloud/RcProtocol.kt").readText()
        assertTrue(protocol.contains("result = o.optString(\"Result\")"))
    }
}
