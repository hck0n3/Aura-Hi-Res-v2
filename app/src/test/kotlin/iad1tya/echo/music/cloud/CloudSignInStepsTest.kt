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
 * Registry row 1235 (owner's log, 2.0.72-beta19: «OneDrive sign-in question not answered (null, asked=1)» then «sign-in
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

    /** lib/rest's text around a Microsoft Graph error body, request ids and all (one of them holds «401»). */
    private fun graph(status: String, code: String, message: String) =
        """Failed to query root for drive "b!AbC401xYz": HTTP error ${status.substringBefore(' ')} ($status) returned body: """ +
            """"{\"error\":{\"code\":\"$code\",\"message\":\"$message\",\"innerError\":{\"date\":\"2026-12-14T10:00:00\",""" +
            """\"request-id\":\"9c4013a1-4010-4f2b-8401-2f0d4c401e77\",\"client-request-id\":\"401e2b9c-4013-4f2b-a401-2f0d4c401e77\"}}}""""

    @Test
    fun `only the HTTP status of rclone's error is ever logged, and it alone sets the reason`() {
        val text = RcResponses.configOut(rootRefused).error
        assertEquals(400, CloudLoginPolicy.httpStatusOf(text))
        assertEquals(403, CloudLoginPolicy.httpStatusOf("Failed to query available drives: HTTP error 403 (403 Forbidden) returned body: \"…\""))
        assertEquals(-1, CloudLoginPolicy.httpStatusOf("No drives found"))
        assertEquals(CloudFailure.OTHER, CloudLoginPolicy.classifyStep(text))
        assertEquals(CloudFailure.OTHER, CloudLoginPolicy.classifyStep("No drives found"))
        // «401» in the drive id and the request ids is not a 401.
        val invalid = graph("400 Bad Request", "invalidRequest", "ObjectHandle is Invalid")
        assertEquals(400, CloudLoginPolicy.httpStatusOf(invalid))
        assertEquals(CloudFailure.OTHER, CloudLoginPolicy.classifyStep(invalid))
        assertEquals(CloudFailure.OTHER, CloudLoginPolicy.classifyStep(graph("404 Not Found", "itemNotFound", "Item not found")))
        // A 403 «Access denied» on the drive is not «the user denied the permission» (they granted it in the browser).
        val forbidden = graph("403 Forbidden", "accessDenied", "Access denied")
        assertEquals(CloudFailure.DENIED, CloudLoginPolicy.classify(forbidden))
        assertEquals(CloudFailure.OTHER, CloudLoginPolicy.classifyStep(forbidden))
        assertEquals(CloudFailure.RECONNECT, CloudLoginPolicy.classifyStep(graph("401 Unauthorized", "InvalidAuthenticationToken", "Access token has expired")))
        assertEquals(
            "no status and rclone could not reach Microsoft",
            CloudFailure.NO_NETWORK,
            CloudLoginPolicy.classifyStep("Failed to query root for drive \"b!x\": Get \"https://graph.microsoft.com/v1.0/drives/b!x/root\": dial tcp: lookup graph.microsoft.com: no such host"),
        )
    }

    /**
     * The loop of [CloudRepository] over OneDrive's real steps (fs/backend_config.go + backend/onedrive/onedrive.go): the
     * number of `config/update` calls it makes, and whether the config ended.
     */
    private fun run(steps: List<JSONObject>): Pair<Int, Boolean> {
        var i = 0
        var out = RcResponses.configOut(steps[i])
        var asked = 0
        var stepErrors = 0
        while (out.state.isNotEmpty()) {
            if (out.error.isNotEmpty() && ++stepErrors >= CloudLoginPolicy.MAX_STEP_ERRORS) return i to false
            val answer = CloudLoginPolicy.reply(ONEDRIVE, out)
            if (answer == null || ++asked > CloudLoginPolicy.MAX_QUESTIONS) return i to false
            out = RcResponses.configOut(steps[++i])
        }
        return i to true
    }

    @Test
    fun `OneDrive's steps end, and a drive that keeps failing stops at its second error`() {
        assertEquals("drive chosen, root answers, config_drive_ok from the parameters", 1 to true, run(listOf(driveQuestion, finished)))
        assertEquals("one refusal, then the drive answers", 3 to true, run(listOf(driveQuestion, rootRefused, driveQuestion, finished)))
        val forever = List(20) { if (it % 2 == 0) driveQuestion else rootRefused }
        assertEquals("the second refusal ends it: no further round trip to Microsoft", 3 to false, run(forever))
        assertEquals(2, CloudLoginPolicy.MAX_STEP_ERRORS)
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
            "var stepErrors = 0",
            "failure = CloudLoginPolicy.classifyStep(out.error)",
            "val status = CloudLoginPolicy.httpStatusOf(out.error)",
            "if (++stepErrors >= CloudLoginPolicy.MAX_STEP_ERRORS) {\n" +
                "                    Timber.tag(TAG).w(\"cloud: %s sign-in step failed twice (%s, http=%d)\", provider.label, failure, status)\n" +
                "                    return on(CloudLoginEvent.Fail(failure))",
            "Timber.tag(TAG).w(\"cloud: %s sign-in step reported a problem (%s, http=%d)\", provider.label, failure, status)",
            "val answer = CloudLoginPolicy.reply(provider, out)",
            "if (answer == null || ++asked > CloudLoginPolicy.MAX_QUESTIONS) {",
            "return on(CloudLoginEvent.Fail(failure))",
            "out = RcResponses.configOut(client.call(RcRequests.continueConfig(provider.remoteName, out.state, answer, parameters)))",
        ).forEach { assertTrue(it, loop.contains(it)) }
        assertFalse("the question alone no longer decides", loop.contains("question?.let { CloudLoginPolicy.answer(provider, it) }"))
        assertFalse("a step error is not read by text markers", loop.contains("CloudLoginPolicy.classify(out.error)"))
        val protocol = File(root, "app/src/main/kotlin/com/music/echo/cloud/RcProtocol.kt").readText()
        assertTrue(protocol.contains("result = o.optString(\"Result\")"))
    }
}
