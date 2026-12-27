package iad1tya.echo.music.tvlink

import java.util.Base64
import org.json.JSONObject

/**
 * Row 907: what the TV says about itself (sealed, shown on the phone before anything is sent): its model and the public key
 * of the pair it made for this code ([TvLinkKeys]; X.509 bytes), which the session is sealed to.
 */
class TvLinkHello(val device: String, val publicKey: ByteArray)

/**
 * Row 907: the Google session the phone hands to the TV — exactly the three values the normal login stores
 * (`completeLogin` in ui/screens/LoginScreen.kt: InnerTubeCookieKey, VisitorDataKey, DataSyncIdKey) — plus the phone's model
 * so the TV can say where it came from. Only ever travels sealed ([TvLinkSeal]); never logged, never put in a backup.
 */
data class TvLinkSession(
    val cookie: String,
    val visitorData: String,
    val dataSyncId: String,
    val fromDevice: String,
    /**
     * Owner 2026-12-01: «que ese QR ya lleve autoconfigurado todo, más la licencia, para evitarle al usuario muchos pasos». The
     * phone's Aura license key and purchase email, so the TV activates the same subscription (and, with key + email, joins the
     * same library sync on its own). Empty when the phone has none. Optional fields of the same version: an older TV ignores
     * them and only signs in; an older phone simply sends none.
     */
    val licenseKey: String = "",
    val licenseEmail: String = "",
    /**
     * Owner 2026-12-03 («el QR de la TV debe conectar el dispositivo a los servicios de Aura para agregarlo a los dispositivos
     * conectados»): the phone's device-sync pairing code (normalized, [iad1tya.echo.music.devicesync.SyncCode]) when the phone pairs
     * by a code, and its own sync server when it set one. Empty when the phone pairs by the license, which the TV gets above.
     */
    val syncCode: String = "",
    val syncServer: String = "",
    /** How the TV must pair: [PAIR_CODE] (with [syncCode]), [PAIR_LICENSE], or empty (the phone does not sync: the TV is left as it is). */
    val syncPairing: String = "",
    /** Whose license it is, as the license server counts people (hashes, [iad1tya.echo.music.license.LicensePerson]). An older phone sends none. */
    val licenseOwner: List<String> = emptyList(),
) {
    override fun toString(): String = "TvLinkSession(<redacted>)"
}

object TvLinkPayload {
    private const val VERSION = 1
    private const val MAX_DEVICE = 60

    /** A device label safe to show: no control characters, at most [MAX_DEVICE] characters, never empty. */
    fun deviceLabel(raw: String?): String =
        raw.orEmpty().filter { !it.isISOControl() }.trim().take(MAX_DEVICE).ifBlank { "Android" }

    fun hello(device: String, publicKey: ByteArray): ByteArray =
        JSONObject()
            .put("v", VERSION)
            .put("device", deviceLabel(device))
            .put("pub", Base64.getEncoder().encodeToString(publicKey))
            .toString()
            .toByteArray(Charsets.UTF_8)

    /** Null unless it is a hello of this version with a key in it. */
    fun parseHello(bytes: ByteArray): TvLinkHello? = runCatching {
        val o = JSONObject(String(bytes, Charsets.UTF_8))
        if (o.optInt("v") != VERSION) return null
        val pub = Base64.getDecoder().decode(o.optString("pub"))
        if (pub.isEmpty()) return null
        TvLinkHello(deviceLabel(o.optString("device")), pub)
    }.getOrNull()

    fun session(s: TvLinkSession): ByteArray =
        JSONObject()
            .put("v", VERSION)
            .put("cookie", s.cookie)
            .put("visitorData", s.visitorData)
            .put("dataSyncId", s.dataSyncId)
            .put("from", deviceLabel(s.fromDevice))
            .apply {
                if (s.licenseKey.isNotBlank()) put("lk", s.licenseKey)
                if (s.licenseEmail.isNotBlank()) put("le", s.licenseEmail)
                if (s.syncCode.isNotBlank()) put("sc", s.syncCode)
                if (s.syncServer.isNotBlank()) put("ss", s.syncServer)
                if (s.syncPairing.isNotBlank()) put("sp", s.syncPairing)
                if (s.licenseOwner.isNotEmpty()) put("lo", org.json.JSONArray(s.licenseOwner))
            }
            .toString()
            .toByteArray(Charsets.UTF_8)

    const val PAIR_CODE = "code"
    const val PAIR_LICENSE = "license"

    /** Null unless it is a session of this version with a cookie, a license key or a pairing code in it. */
    fun parseSession(bytes: ByteArray): TvLinkSession? = runCatching {
        val o = JSONObject(String(bytes, Charsets.UTF_8))
        if (o.optInt("v") != VERSION) return null
        val cookie = o.optString("cookie")
        val licenseKey = o.optString("lk").trim()
        val syncCode = o.optString("sc").trim()
        if (cookie.isBlank() && licenseKey.isBlank() && syncCode.isBlank()) return null
        TvLinkSession(
            cookie,
            o.optString("visitorData"),
            o.optString("dataSyncId"),
            deviceLabel(o.optString("from")),
            licenseKey = licenseKey,
            licenseEmail = o.optString("le").trim(),
            syncCode = syncCode,
            syncServer = o.optString("ss").trim(),
            syncPairing = o.optString("sp").trim(),
            licenseOwner = o.optJSONArray("lo")?.let { a -> (0 until a.length()).map(a::optString).filter { it.isNotBlank() } }.orEmpty(),
        )
    }.getOrNull()
}

/**
 * Owner 2026-12-03: which device-sync room the TV must join so it shows among the phone's connected devices. The phone's typed code
 * wins (as in DeviceSyncEngine). A phone the user left «Sin emparejar» (license pairing switched off, no code) stays unpaired: [Plan.None].
 * A phone paired by its license sends no code: the license the TV receives puts it in the same room. Otherwise (no code and no license
 * room: a master key or the demo) a new code is made for both — the phone had no room, so no backup secret changes (row 851).
 */
object TvLinkPairing {
    sealed interface Plan {
        /** Send this normalized code; [created] = the phone did not have it yet and must store it too. */
        data class Code(val code: String, val created: Boolean) : Plan
        data object License : Plan
        data object None : Plan
    }

    fun plan(phoneCode: String?, autoPairOn: Boolean, hasLicenseRoom: Boolean, newCode: () -> String): Plan {
        iad1tya.echo.music.devicesync.SyncCode.normalize(phoneCode.orEmpty())?.let { return Plan.Code(it, created = false) }
        if (!autoPairOn) return Plan.None
        if (hasLicenseRoom) return Plan.License
        return Plan.Code(newCode(), created = true)
    }
}
