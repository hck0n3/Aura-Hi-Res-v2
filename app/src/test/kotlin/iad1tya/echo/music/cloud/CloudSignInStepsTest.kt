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

    /** rclone's config_driveid question (onedrive.go `chooseDrive`: value = drive id, help = "<name> (<driveType>)"). */
    private fun drives(vararg examples: Pair<String, String>) = JSONObject()
        .put("State", "driveid_final")
        .put(
            "Option",
            JSONObject().put("Name", "config_driveid").put("Help", "Select drive you want to use").put(
                "Examples",
                org.json.JSONArray(examples.map { (value, help) -> JSONObject().put("Value", value).put("Help", help) }),
            ),
        )
        .put("Error", "").put("Result", "")

    /** Shaped like the account in the rclone forum thread (made-up ids): Bundles and OneDrive share one id. */
    private val forumDrives = drives(
        "drive-main" to "Bundles_XXX (personal)",
        "drive-archive" to "ODCMetadataArchive (personal)",
        "drive-main" to "OneDrive (personal)",
        "drive-x1" to "XXX (personal)",
        "drive-x2" to "YYY (personal)",
    )
    private val noOneDrive = drives(
        "drive-archive" to "ODCMetadataArchive (personal)",
        "drive-other" to "Photos (personal)",
        "drive-docs" to "Documents (documentLibrary)",
        "drive-more" to "More (personal)",
    )

    /** Another «(personal)» drive, with its own id, listed before the one named OneDrive. */
    private val archiveFirst = drives(
        "drive-archive" to "ODCMetadataArchive (personal)",
        "drive-bundles" to "Bundles_XXX (personal)",
        "drive-main" to "OneDrive (personal)",
    )

    /** One own drive and a SharePoint library. */
    private val oneOwn = drives("drive-own" to "Photos (personal)", "drive-docs" to "Documents (documentLibrary)")

    /** A step error at `driveid_final` with lib/rest's text for [status] (onedrive.go:801). */
    private fun stepError(status: String) = JSONObject()
        .put("State", "choose_type").put("Option", JSONObject.NULL).put("Result", "")
        .put("Error", "Failed to query root for drive \"drive-x\": HTTP error ${status.substringBefore(' ')} ($status) returned body: \"{}\"")

    private val busy = stepError("503 Service Unavailable")
    private val forbidden = stepError("403 Forbidden")
    private val unauthorized = stepError("401 Unauthorized")

    private data class Outcome(val calls: Int, val ended: Boolean, val offered: List<String>, val failure: CloudFailure? = null)

    /**
     * The loop of [CloudRepository] over OneDrive's real steps (fs/backend_config.go + backend/onedrive/onedrive.go): the
     * number of `config/update` calls it makes, whether the config ended, the drives it offered and why it failed.
     */
    private fun run(steps: List<JSONObject>): Outcome {
        var i = 0
        var out = RcResponses.configOut(steps[i])
        var asked = 0
        var failure = CloudFailure.OTHER
        var stepFailures = 0
        var otherFailures = 0
        val refused = mutableSetOf<String>()
        var offeredDrive: String? = null
        val offered = mutableListOf<String>()
        var driveCount = 0
        while (out.state.isNotEmpty()) {
            if (out.error.isNotEmpty()) {
                if (failure != CloudFailure.RECONNECT) failure = CloudLoginPolicy.classifyStep(out.error)
                val drive = offeredDrive
                var refusal = false
                if (drive != null && CloudLoginPolicy.isDriveRefusal(CloudLoginPolicy.httpStatusOf(out.error))) {
                    refused += drive
                    refusal = true
                }
                offeredDrive = null
                if (++stepFailures >= CloudLoginPolicy.stepErrorLimit(driveCount) ||
                    (!refusal && ++otherFailures >= CloudLoginPolicy.MAX_STEP_ERRORS)
                ) {
                    return Outcome(i, false, offered, failure)
                }
            }
            val question = out.question
            val answer = CloudLoginPolicy.reply(ONEDRIVE, out, refused)
            if (answer == null || ++asked > CloudLoginPolicy.MAX_QUESTIONS) return Outcome(i, false, offered, failure)
            if (question?.name == "config_driveid") {
                driveCount = CloudLoginPolicy.driveCandidates(question.examples).size
                offeredDrive = answer
                offered += answer
            }
            out = RcResponses.configOut(steps[++i])
        }
        return Outcome(i, true, offered)
    }

    @Test
    fun `OneDrive's steps end, and a lone drive that keeps failing stops at its second error`() {
        assertEquals("drive chosen, root answers, config_drive_ok from the parameters", Outcome(1, true, listOf("b!me")), run(listOf(driveQuestion, finished)))
        assertEquals("one refusal, then the drive answers", Outcome(3, true, listOf("b!me", "b!me")), run(listOf(driveQuestion, rootRefused, driveQuestion, finished)))
        val forever = List(20) { if (it % 2 == 0) driveQuestion else rootRefused }
        assertEquals("the second refusal ends it: no further round trip to Microsoft", Outcome(3, false, listOf("b!me", "b!me"), CloudFailure.OTHER), run(forever))
        assertEquals(2, CloudLoginPolicy.MAX_STEP_ERRORS)
        // The parameters answer every other OneDrive question of v1.76.0 inside rclone (choices).
        val od = CloudLoginPolicy.createParameters(ONEDRIVE)
        for (name in listOf("config_is_local", "config_type", "config_drive_ok")) assertTrue(name, od.containsKey(name))
    }

    @Test
    fun `the drive named OneDrive goes first, then the user's own, without repeats, three at most`() {
        val first = RcResponses.configOut(archiveFirst).question!!.examples
        assertEquals("OneDrive before a «(personal)» drive listed earlier", listOf("drive-main", "drive-archive", "drive-bundles"), CloudLoginPolicy.driveCandidates(first))
        assertEquals("drive-main", CloudLoginPolicy.pickDrive(first))
        val forum = RcResponses.configOut(forumDrives).question!!.examples
        assertEquals(listOf("drive-main", "drive-archive", "drive-x1"), CloudLoginPolicy.driveCandidates(forum))
        val other = RcResponses.configOut(noOneDrive).question!!.examples
        assertEquals("own drives only, never a library", listOf("drive-archive", "drive-other", "drive-more"), CloudLoginPolicy.driveCandidates(other))
        assertEquals(
            "a business account: the drive named OneDrive first too",
            listOf("b!od", "b!team"),
            CloudLoginPolicy.driveCandidates(listOf("b!team" to "Team (business)", "b!lib" to "Docs (documentLibrary)", "b!od" to "OneDrive (business)")),
        )
        assertEquals("drive-archive", CloudLoginPolicy.nextDrive(other, setOf("drive-x")))
        assertEquals("drive-other", CloudLoginPolicy.nextDrive(other, setOf("drive-archive")))
        assertEquals("all refused: the best again", "drive-archive", CloudLoginPolicy.nextDrive(other, setOf("drive-archive", "drive-other", "drive-more")))
        assertNull(CloudLoginPolicy.nextDrive(emptyList(), emptySet()))
        assertEquals(2, CloudLoginPolicy.stepErrorLimit(0))
        assertEquals(2, CloudLoginPolicy.stepErrorLimit(1))
        assertEquals(3, CloudLoginPolicy.stepErrorLimit(3))
        assertEquals(3, CloudLoginPolicy.stepErrorLimit(9))
    }

    @Test
    fun `a SharePoint library is never a retry, and only taken when the account has no own drive (row 890)`() {
        val own = RcResponses.configOut(oneOwn).question!!.examples
        assertEquals(listOf("drive-own"), CloudLoginPolicy.driveCandidates(own))
        assertEquals("after a refusal the own drive again, not the library", "drive-own", CloudLoginPolicy.nextDrive(own, setOf("drive-own")))
        assertEquals(
            Outcome(3, false, listOf("drive-own", "drive-own"), CloudFailure.OTHER),
            run(List(20) { if (it % 2 == 0) oneOwn else rootRefused }),
        )
        val libraries = listOf("lib-1" to "Documents (documentLibrary)", "lib-2" to "Shared (documentLibrary)")
        assertEquals(listOf("lib-1"), CloudLoginPolicy.driveCandidates(libraries))
        assertEquals("lib-1", CloudLoginPolicy.nextDrive(libraries, setOf("lib-1")))
    }

    @Test
    fun `a refused drive is followed by the next one, one try each, then the sign-in ends`() {
        assertEquals(
            Outcome(5, true, listOf("drive-archive", "drive-other", "drive-more")),
            run(listOf(noOneDrive, rootRefused, noOneDrive, rootRefused, noOneDrive, finished)),
        )
        assertEquals(
            "three candidates, three refusals: no fourth round trip",
            Outcome(5, false, listOf("drive-archive", "drive-other", "drive-more"), CloudFailure.OTHER),
            run(List(20) { if (it % 2 == 0) noOneDrive else rootRefused }),
        )
        assertEquals(Outcome(1, true, listOf("drive-main")), run(listOf(forumDrives, finished)))
        assertEquals(5, CloudLoginPolicy.MAX_QUESTIONS)
    }

    @Test
    fun `only a 400 or 404 moves on to the next drive, and a 401 stays the reason`() {
        assertTrue(CloudLoginPolicy.isDriveRefusal(400) && CloudLoginPolicy.isDriveRefusal(404))
        for (status in listOf(401, 403, 429, 500, 503, -1)) assertFalse("$status", CloudLoginPolicy.isDriveRefusal(status))
        assertEquals(
            "a busy server: the same drive again",
            Outcome(3, true, listOf("drive-archive", "drive-archive")),
            run(listOf(noOneDrive, busy, noOneDrive, finished)),
        )
        assertEquals(
            "busy, then refused: the next drive",
            Outcome(5, true, listOf("drive-archive", "drive-archive", "drive-other")),
            run(listOf(noOneDrive, busy, noOneDrive, rootRefused, noOneDrive, finished)),
        )
        assertEquals(
            "a 401 earlier wins over a later refusal",
            Outcome(5, false, listOf("drive-archive", "drive-archive", "drive-other"), CloudFailure.RECONNECT),
            run(listOf(noOneDrive, unauthorized, noOneDrive, rootRefused, noOneDrive, rootRefused, noOneDrive)),
        )
    }

    @Test
    fun `errors that are not a drive's refusal stop at the second, even with three candidates`() {
        assertFalse(CloudLoginPolicy.isDriveRefusal(403))
        assertEquals(
            "403 on the same drive twice: no third root read",
            Outcome(3, false, listOf("drive-archive", "drive-archive"), CloudFailure.OTHER),
            run(List(20) { if (it % 2 == 0) noOneDrive else forbidden }),
        )
        assertEquals(
            Outcome(3, false, listOf("drive-archive", "drive-archive"), CloudFailure.RECONNECT),
            run(List(20) { if (it % 2 == 0) noOneDrive else unauthorized }),
        )
        assertEquals(
            Outcome(3, false, listOf("drive-archive", "drive-archive"), CloudFailure.OTHER),
            run(List(20) { if (it % 2 == 0) noOneDrive else busy }),
        )
        assertEquals(
            "refusals keep one try per candidate",
            Outcome(5, false, listOf("drive-archive", "drive-other", "drive-more"), CloudFailure.OTHER),
            run(List(20) { if (it % 2 == 0) noOneDrive else rootRefused }),
        )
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
            "var stepFailures = 0",
            "val refusedDrives = mutableSetOf<String>()",
            "if (failure != CloudFailure.RECONNECT) failure = CloudLoginPolicy.classifyStep(out.error)",
            "val drive = offeredDrive",
            "var refusal = false",
            "if (drive != null && CloudLoginPolicy.isDriveRefusal(status)) {\n" +
                "                    refusedDrives += drive\n" +
                "                    refusal = true\n" +
                "                }\n" +
                "                offeredDrive = null\n",
            "var otherFailures = 0",
            "val status = CloudLoginPolicy.httpStatusOf(out.error)",
            "if (++stepFailures >= CloudLoginPolicy.stepErrorLimit(driveCount) ||\n" +
                "                    (!refusal && ++otherFailures >= CloudLoginPolicy.MAX_STEP_ERRORS)\n" +
                "                ) {\n" +
                "                    Timber.tag(TAG).w(\"cloud: %s sign-in step failed %d times (%s, http=%d)\", provider.label, stepFailures, failure, status)\n" +
                "                    return on(CloudLoginEvent.Fail(failure))",
            "Timber.tag(TAG).w(\"cloud: %s sign-in step reported a problem (%s, http=%d)\", provider.label, failure, status)",
            "val answer = CloudLoginPolicy.reply(provider, out, refusedDrives)",
            "driveCount = candidates.size",
            "offeredDrive = answer",
            // Only the rank and the number of drives: never a drive id or name.
            "Timber.tag(TAG).i(\"cloud: %s drive candidate %d/%d\", provider.label, candidates.indexOf(answer) + 1, question.examples.size)",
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
