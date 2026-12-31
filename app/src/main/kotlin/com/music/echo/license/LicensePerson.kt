package iad1tya.echo.music.license

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import iad1tya.echo.music.constants.AccountChannelHandleKey
import iad1tya.echo.music.constants.AccountEmailKey
import iad1tya.echo.music.constants.DataSyncIdKey
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.isLoggedCookie
import java.security.MessageDigest
import kotlinx.coroutines.flow.first

/**
 * Whose device this is, as the license server counts people (owner 2026-12-26): one person has up to three devices, and a shared
 * license is two people with one device each. A person is a Google account.
 *
 * The server gets tags, never the email or the handle: each is hashed with the license key. `crates/license/src/person.rs` in Aura PC
 * writes the same text; the two must agree, or one person's phone and computer would count as two people.
 */
object LicensePerson {
    /** A paid license, all of one person. */
    const val DEVICES = 3

    /** A master key: the device the owner activates and three more of that same person (owner 2026-12-31). Only it answers «full». */
    const val MASTER_DEVICES = 4

    /** All the names that outlive a session go, as Google leaves some out: one in common is the same person. The email goes first. */
    fun tags(licenseKey: String, email: String?, dataSyncId: String?, handle: String?): List<String> =
        (listOf(tag(licenseKey, "mail", email)) +
            // `channel||user` on a brand channel, `user||` on the personal one: both go, or one account would be two people.
            dataSyncId.orEmpty().split("||").map { tag(licenseKey, "sync", it) } +
            tag(licenseKey, "handle", handle)).filterNotNull()

    /**
     * Whether [person] is somebody else than the [owner] a license came from by QR (owner 2026-12-26, a master key: «siempre del mismo
     * dueño, que no se pueda compartir a menos que se ingrese manualmente»). With nobody signed in, or no owner known, it is not.
     */
    fun another(owner: Collection<String>, person: List<String>?): Boolean =
        owner.isNotEmpty() && !person.isNullOrEmpty() && person.none { it in owner }

    /**
     * Whether an activation leaves a master key tied to an account. A QR ([sent]) that only brings the same key again, to sign in or to
     * sync, does not tie a device where it was typed or that is older than the rule. `owner_kept` in Aura PC.
     */
    fun tiedByQr(sent: Boolean, knownMaster: Boolean, wasByQr: Boolean): Boolean = sent && (!knownMaster || wasByQr)

    private fun tag(licenseKey: String, kind: String, raw: String?): String? {
        val value = raw.orEmpty().trim().lowercase()
        if (value.isEmpty() || value == "undefined" || value == "null") return null
        return MessageDigest.getInstance("SHA-256").digest("aura-person:${licenseKey.trim()}|$kind:$value".toByteArray())
            .joinToString("") { "%02x".format(it) }.take(32)
    }

    /** The account in use; empty with nobody signed in. */
    suspend fun current(context: Context, licenseKey: String): List<String> = of(context.dataStore.data.first(), licenseKey)

    fun of(prefs: Preferences, licenseKey: String): List<String> {
        if (!isLoggedCookie(prefs[InnerTubeCookieKey].orEmpty())) return emptyList()
        return tags(licenseKey, prefs[AccountEmailKey], prefs[DataSyncIdKey], prefs[AccountChannelHandleKey])
    }
}
