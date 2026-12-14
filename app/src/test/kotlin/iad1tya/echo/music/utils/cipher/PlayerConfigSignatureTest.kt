package iad1tya.echo.music.utils.cipher

import iad1tya.echo.music.utils.cipher.PlayerConfigSignature.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/**
 * Row 1203 (owner 2026-12-14, «AUTORIZO TODO ESTO», item 4): signed `player_configs.json`. The `.sig` is one line,
 * `<sha256 hex of the json> <base64 DER signature>`. Uses a key pair generated here, never the real one; one test checks
 * the EMBEDDED public key against a signature made by `openssl dgst -sha256 -sign` (the robot's command) over a fixed
 * non-secret text.
 */
class PlayerConfigSignatureTest {

    private val body = """[{"hash":"b6fad11a","signatureTimestamp":20795}]""".toByteArray(Charsets.UTF_8)

    private fun keyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    private fun der(kp: KeyPair, bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(
            Signature.getInstance("SHA256withECDSA").run {
                initSign(kp.private)
                update(bytes)
                sign()
            },
        )

    /** The `.sig` line the robot publishes for [bytes]. */
    private fun sign(kp: KeyPair, bytes: ByteArray): String =
        PlayerConfigSignature.sha256Hex(bytes) + " " + der(kp, bytes)

    private fun spki(kp: KeyPair) = Base64.getEncoder().encodeToString(kp.public.encoded)

    @Test
    fun `valid signature is accepted`() {
        val kp = keyPair()
        val verdict = PlayerConfigSignature.verify(body, sign(kp, body) + "\n", spki(kp))
        val line = sign(kp, body)
        // The hex case does not matter.
        assertEquals(Verdict.VALID, PlayerConfigSignature.verify(body, line.substringBefore(' ').uppercase() + " " + line.substringAfter(' '), spki(kp)))
        assertEquals(Verdict.VALID, verdict)
        assertTrue(PlayerConfigSignature.accepts(verdict))
        assertTrue(PlayerConfigSignature.accepts(verdict, requireSignature = true))
    }

    @Test
    fun `a signature for these bytes that does not verify is rejected`() {
        val kp = keyPair()
        val hash = PlayerConfigSignature.sha256Hex(body)
        // The hash names THIS json, but the signature is someone else's or garbage: a forgery.
        assertEquals(Verdict.INVALID, PlayerConfigSignature.verify(body, sign(keyPair(), body), spki(kp)))
        assertEquals(Verdict.INVALID, PlayerConfigSignature.verify(body, "$hash ${der(kp, "other".toByteArray())}", spki(kp)))
        assertEquals(Verdict.INVALID, PlayerConfigSignature.verify(body, "$hash AAAA", spki(kp)))
        assertEquals(Verdict.INVALID, PlayerConfigSignature.verify(body, "$hash not-base64!!", spki(kp)))
        // Not the one-line format at all.
        assertEquals(Verdict.INVALID, PlayerConfigSignature.verify(body, der(kp, body), spki(kp)))
        assertEquals(Verdict.INVALID, PlayerConfigSignature.verify(body, "nothex ${der(kp, body)}", spki(kp)))
        assertEquals(Verdict.INVALID, PlayerConfigSignature.verify(body, sign(kp, body) + " extra", spki(kp)))
        assertFalse(PlayerConfigSignature.accepts(Verdict.INVALID))
        assertFalse(PlayerConfigSignature.accepts(Verdict.INVALID, requireSignature = false))
    }

    @Test
    fun `a signature for another version of the json is stale, not a forgery`() {
        val kp = keyPair()
        val oldSig = sign(kp, body)
        val newJson = body.copyOf().also { it[it.size - 3] = '6'.code.toByte() }
        // CDN skew (new json, old .sig) or an unsigned hand edit that left the old .sig behind.
        assertEquals(Verdict.STALE, PlayerConfigSignature.verify(newJson, oldSig, spki(kp)))
        assertEquals(Verdict.VALID, PlayerConfigSignature.verify(newJson, sign(kp, newJson), spki(kp)))
        assertTrue(PlayerConfigSignature.accepts(Verdict.STALE, requireSignature = false))
        assertFalse(PlayerConfigSignature.accepts(Verdict.STALE, requireSignature = true))
    }

    @Test
    fun `absent signature is accepted only in transition mode`() {
        assertEquals(Verdict.ABSENT, PlayerConfigSignature.verify(body, null, spki(keyPair())))
        assertEquals(Verdict.ABSENT, PlayerConfigSignature.verify(body, "  \n", spki(keyPair())))
        assertTrue(PlayerConfigSignature.accepts(Verdict.ABSENT, requireSignature = false))
        assertFalse(PlayerConfigSignature.accepts(Verdict.ABSENT, requireSignature = true))
        // Transition: the robot does not sign until the owner adds PLAYER_CONFIG_SIGNING_KEY.
        assertFalse(PlayerConfigSignature.REQUIRE_SIGNATURE)
    }

    @Test
    fun `embedded public key verifies an openssl signature`() {
        val fixture = "Aura player config signature fixture\n".toByteArray(Charsets.UTF_8)
        // `printf '%s %s' "$(sha256sum f | cut -d' ' -f1)" "$(openssl dgst -sha256 -sign key.pem f | base64 -w0)"`
        val sigLine =
            "2eb52e50c9934e1ef820b9fbda7408f74eeca5012e563937b2cd99ba35892e9f " +
                "MEUCIQCcCfWdXVjLKvutyVIZEWIayEodtpvLmFY22d2AOuj3WAIgJ0Y/308MKJHJlhxLzCmH+QnKFd1wfuu35meJljUqZJA="
        assertEquals(PlayerConfigSignature.sha256Hex(fixture), sigLine.substringBefore(' '))
        assertEquals(Verdict.VALID, PlayerConfigSignature.verify(fixture, sigLine))
        assertEquals(Verdict.STALE, PlayerConfigSignature.verify(fixture.copyOf(fixture.size - 1), sigLine))
    }

    @Test
    fun `primary fetch checks the signature before parsing`() {
        val root = File("").absoluteFile.let { if (File(it, "app").exists()) it else it.parentFile }
        val text = File(root, "app/src/main/kotlin/com/music/echo/utils/cipher/RemotePlayerConfig.kt").readText()
        assertTrue(text.contains("const val REMOTE_CONFIG_SIG_URL = \"\$REMOTE_CONFIG_URL.sig\""))
        val verify = text.indexOf("PlayerConfigSignature.verify(it, httpGet(REMOTE_CONFIG_SIG_URL")
        val accepts = text.indexOf("PlayerConfigSignature.accepts(verdict)")
        val parse = text.indexOf("val parsed = parseConfigs(body)", verify)
        assertTrue(verify > 0 && accepts > verify && parse > accepts)
        // A stale pair is not a connection failure for «Forzar actualización», and is retried once per json version.
        val stale = text.substringAfter("verdict == PlayerConfigSignature.Verdict.STALE) {").substringBefore("} else if (body == null)")
        assertTrue(stale.contains("reachedPrimary = true") && stale.contains("scheduleStaleRetry("))
        val retry = text.substringAfter("private fun scheduleStaleRetry(").substringBefore("/** Replace the in-memory map")
        assertTrue(retry.contains("if (staleRetriedForSha == jsonSha) return"))
        assertFalse("the retry does not spend the forceRefresh cooldown", retry.contains("lastForcedAttemptMs"))
    }
}
