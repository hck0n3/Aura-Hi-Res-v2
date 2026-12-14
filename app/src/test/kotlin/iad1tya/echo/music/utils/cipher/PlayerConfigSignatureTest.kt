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
 * Row 1203 (owner 2026-12-14, «AUTORIZO TODO ESTO», item 4): signed `player_configs.json`. Uses a key pair generated
 * here, never the real one; the last test checks the EMBEDDED public key against a signature made by `openssl dgst
 * -sha256 -sign` (the robot's command) over a fixed non-secret text.
 */
class PlayerConfigSignatureTest {

    private val body = """[{"hash":"b6fad11a","signatureTimestamp":20795}]""".toByteArray(Charsets.UTF_8)

    private fun keyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    private fun sign(kp: KeyPair, bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(
            Signature.getInstance("SHA256withECDSA").run {
                initSign(kp.private)
                update(bytes)
                sign()
            },
        )

    private fun spki(kp: KeyPair) = Base64.getEncoder().encodeToString(kp.public.encoded)

    @Test
    fun `valid signature is accepted`() {
        val kp = keyPair()
        val verdict = PlayerConfigSignature.verify(body, sign(kp, body) + "\n", spki(kp))
        assertEquals(Verdict.VALID, verdict)
        assertTrue(PlayerConfigSignature.accepts(verdict))
        assertTrue(PlayerConfigSignature.accepts(verdict, requireSignature = true))
    }

    @Test
    fun `invalid signature is rejected`() {
        val kp = keyPair()
        val sig = sign(kp, body)
        val tampered = body.copyOf().also { it[it.size - 3] = '6'.code.toByte() }
        assertEquals(Verdict.INVALID, PlayerConfigSignature.verify(tampered, sig, spki(kp)))
        assertEquals(Verdict.INVALID, PlayerConfigSignature.verify(body, sig, spki(keyPair())))
        assertEquals(Verdict.INVALID, PlayerConfigSignature.verify(body, "AAAA", spki(kp)))
        assertEquals(Verdict.INVALID, PlayerConfigSignature.verify(body, "not base64 !!", spki(kp)))
        assertFalse(PlayerConfigSignature.accepts(Verdict.INVALID))
        assertFalse(PlayerConfigSignature.accepts(Verdict.INVALID, requireSignature = false))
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
        val opensslSig =
            "MEUCIQCcCfWdXVjLKvutyVIZEWIayEodtpvLmFY22d2AOuj3WAIgJ0Y/308MKJHJlhxLzCmH+QnKFd1wfuu35meJljUqZJA="
        assertEquals(Verdict.VALID, PlayerConfigSignature.verify(fixture, opensslSig))
        assertEquals(Verdict.INVALID, PlayerConfigSignature.verify(fixture.copyOf(fixture.size - 1), opensslSig))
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
    }
}
