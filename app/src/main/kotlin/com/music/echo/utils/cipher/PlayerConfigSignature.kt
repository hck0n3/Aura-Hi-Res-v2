package iad1tya.echo.music.utils.cipher

import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Row 1203 (owner 2026-12-14, «AUTORIZO TODO ESTO», item 4): signature of Aura's own `player_configs.json`.
 *
 * FORMAT (the server side — the autoheal robot — must produce exactly this):
 *  - `player_configs.json.sig` next to the json on `main` ([RemotePlayerConfig.REMOTE_CONFIG_SIG_URL]);
 *  - ONE line, no trailing newline: `<sha256 hex of the exact json bytes> <base64 DER ECDSA signature>`, the signature
 *    being P-256 / SHA256withECDSA over the EXACT bytes of `player_configs.json` as served
 *    (`openssl dgst -sha256 -sign <private.pem> player_configs.json | base64 -w0`); surrounding whitespace is ignored;
 *  - the private key lives only in the repository secret `PLAYER_CONFIG_SIGNING_KEY`; never in the repo or the app;
 *  - a hand edit of the json must re-sign it or delete the `.sig` in the same commit (AGENTS.md).
 *
 * The hash binds the `.sig` to one version of the json, so a pair from two different versions (the CDN serves the two
 * URLs from separate caches for up to 5 min, or an unsigned hand edit) reads as [Verdict.STALE], not as a forgery.
 *
 * ECDSA P-256 because `java.security` has it on every supported Android (minSdk 26) with no library
 * (same reason as `edge/EdgeSignature`, which reads WebCrypto's raw r||s instead of DER).
 */
internal object PlayerConfigSignature {

    /**
     * Transition switch. false: an ABSENT or STALE `.sig` is accepted as before (one INFO line), because the robot only
     * signs once the owner has added the `PLAYER_CONFIG_SIGNING_KEY` secret and auto-repair must not break meanwhile; a
     * `.sig` for THIS json whose signature fails ([Verdict.INVALID]) is always rejected. Flip to true (in a beta) once
     * every published `player_configs.json` on `main` has come with a valid `.sig` for a while: from then on an unsigned
     * or mismatched file is not applied (a STALE one is retried once, shortly after).
     */
    const val REQUIRE_SIGNATURE = false

    /** X.509 SubjectPublicKeyInfo (base64 DER) of the P-256 key whose private half is `PLAYER_CONFIG_SIGNING_KEY`. */
    const val PUBLIC_KEY_SPKI_B64 =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEn0C78iAllqUOS0x8Smz2U3Y64/3Z0TMIU+JJhb5qkGYW7R1KLPUne74u1ziMXufziPK660ENnf4xDXEs8AwDpQ=="

    enum class Verdict {
        /** The `.sig` is for these bytes and the signature verifies. */
        VALID,

        /** The `.sig` is for these bytes (or unreadable) and the signature does not verify: a forgery. */
        INVALID,

        /** No `.sig` published. */
        ABSENT,

        /** The `.sig` names another version of the json: a mismatched pair (CDN skew, unsigned hand edit). */
        STALE,
    }

    private val SHA256_HEX = Regex("^[0-9a-fA-F]{64}$")

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** [signatureText] null or blank = no `.sig` published. Never throws: anything malformed is [Verdict.INVALID]. */
    fun verify(body: ByteArray, signatureText: String?, publicKeySpkiB64: String = PUBLIC_KEY_SPKI_B64): Verdict {
        if (signatureText.isNullOrBlank()) return Verdict.ABSENT
        return try {
            val parts = signatureText.trim().split(Regex("\\s+"))
            if (parts.size != 2 || !SHA256_HEX.matches(parts[0])) return Verdict.INVALID
            if (!parts[0].equals(sha256Hex(body), ignoreCase = true)) return Verdict.STALE
            val der = Base64.getDecoder().decode(parts[1])
            val key = KeyFactory.getInstance("EC")
                .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(publicKeySpkiB64)))
            val ok = Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(body)
                verify(der)
            }
            if (ok) Verdict.VALID else Verdict.INVALID
        } catch (_: Exception) {
            Verdict.INVALID
        }
    }

    /** Whether a remote body with this [verdict] may replace the last good config. */
    fun accepts(verdict: Verdict, requireSignature: Boolean = REQUIRE_SIGNATURE): Boolean = when (verdict) {
        Verdict.VALID -> true
        Verdict.INVALID -> false
        Verdict.ABSENT, Verdict.STALE -> !requireSignature
    }
}
