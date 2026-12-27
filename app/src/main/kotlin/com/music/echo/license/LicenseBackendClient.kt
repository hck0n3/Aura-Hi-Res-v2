package iad1tya.echo.music.license

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * Talks to the Aura Hi-Res Player license Worker, which verifies the Gumroad subscription and enforces one
 * device per key (or several, when the purchase email is sent along). Any network/parse failure maps to [LicenseStatus.NETWORK_ERROR] so the caller can
 * fall back to the offline grace window.
 */
class LicenseBackendClient(
    private val http: HttpClient = HttpClient(OkHttp),
) {
    /** A verification plus whether the Worker confirmed the typed email (row 531: only then do the buyer's devices pair by themselves). */
    data class Result(
        val status: LicenseStatus,
        val emailVerified: Boolean,
        val masterKey: Boolean = false,
        val sharedNow: Boolean = false,
        val ownDevices: Int = 1,
        val counted: Boolean = false,
    )

    /**
     * [email] is the purchase email, optional: with it (and when it matches the one on the Gumroad purchase) the Worker lets
     * the same key run on up to its device limit; without it the key keeps working on ONE device, exactly as before.
     * [person] is [LicensePerson.tags] (empty: nobody signed in; null: not known). [share] keeps a place for one more person and
     * lets go of this person's other devices. [counted]: activated since a master key has a limit per person, so it may be refused.
     */
    suspend fun verify(licenseKey: String, deviceId: String, email: String? = null): LicenseStatus =
        verifyDetailed(licenseKey, deviceId, email).status

    suspend fun verifyDetailed(
        licenseKey: String,
        deviceId: String,
        email: String? = null,
        person: List<String>? = null,
        share: Boolean = false,
        counted: Boolean = false,
    ): Result =
        try {
            val payload = buildJsonObject {
                put("license_key", licenseKey)
                put("device_id", deviceId)
                if (!email.isNullOrBlank()) put("email", email.trim())
                if (person != null) put("person", JsonArray(person.map(::JsonPrimitive)))
                if (share) put("share", true)
                if (counted) put("counted", true)
            }.toString()
            val body = http.post(VERIFY_URL) {
                setBody(TextContent(payload, ContentType.Application.Json))
            }.bodyAsText()
            val status = LicenseStatusParser.parse(body)
            val active = status == LicenseStatus.ACTIVE
            Result(
                status,
                active && LicenseStatusParser.emailVerified(body),
                active && LicenseStatusParser.masterKey(body),
                sharedNow = active && LicenseStatusParser.sharedNow(body),
                ownDevices = LicenseStatusParser.ownDevices(body),
                counted = active && LicenseStatusParser.counted(body),
            )
        } catch (e: Exception) {
            Result(LicenseStatus.NETWORK_ERROR, false)
        }

    /**
     * Server-authoritative demo. With [start] = false this only checks whether a demo is already on
     * record for [deviceId]; with [start] = true it registers one if absent. The demo start is keyed
     * to the device (ANDROID_ID) on the server, so clearing app data can't reset the 3-day demo.
     * Returns null on any network/parse error (caller falls back to local/offline handling).
     */
    suspend fun fetchDemo(deviceId: String, start: Boolean): DemoResult? =
        try {
            val payload = buildJsonObject {
                put("device_id", deviceId)
                put("start", start)
            }.toString()
            val text = http.post(DEMO_URL) {
                setBody(TextContent(payload, ContentType.Application.Json))
            }.bodyAsText()
            val obj = Json.parseToJsonElement(text).jsonObject
            when (obj["status"]?.jsonPrimitive?.contentOrNull) {
                "ok" -> {
                    val started = obj["demo_started_at"]?.jsonPrimitive?.longOrNull
                    val serverTime = obj["server_time"]?.jsonPrimitive?.longOrNull
                    if (started != null && serverTime != null) {
                        DemoResult(hasDemo = true, startedAt = started, serverTime = serverTime)
                    } else null
                }
                "none" -> {
                    val serverTime = obj["server_time"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis()
                    DemoResult(hasDemo = false, startedAt = 0L, serverTime = serverTime)
                }
                else -> null // "error"/unknown -> treat as unreachable
            }
        } catch (e: Exception) {
            null
        }

    companion object {
        private const val VERIFY_URL = "https://round-math-d64e.toberto4000.workers.dev/verify"
        private const val DEMO_URL = "https://round-math-d64e.toberto4000.workers.dev/demo"
    }
}

/** Result of a server demo check: whether a demo exists and its server-side start time. */
data class DemoResult(val hasDemo: Boolean, val startedAt: Long, val serverTime: Long)
