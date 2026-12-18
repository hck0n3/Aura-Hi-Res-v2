package iad1tya.echo.music.license

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1639 (owner order 2026-12-18, «A. Cifrar la clave en el teléfono»): the license key is kept sealed with the
 * Android Keystore (AES/GCM, non-exportable), read and written in ONE place each, migrated from the plain copy only after the
 * sealed one opened back to the same key, and never able to lock a paying user out when the Keystore fails.
 */
class LicenseKeyAtRestGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun read(path: String) = File(root, path).also { assertTrue("$path moved", it.isFile) }.readText()

    private val main = "app/src/main/kotlin/com/music/echo"

    @Test
    fun `the vault seals with a non-exportable Android Keystore AES-GCM key and never throws`() {
        val vault = read("$main/license/LicenseKeyVault.kt")
        assertTrue(vault.contains("private const val KEYSTORE = \"AndroidKeyStore\""))
        assertTrue(vault.contains("private const val TRANSFORMATION = \"AES/GCM/NoPadding\""))
        assertTrue(vault.contains("KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)"))
        assertTrue(vault.contains(".setBlockModes(KeyProperties.BLOCK_MODE_GCM)"))
        // a sealed value is handed out only when it opens back to the same key
        assertTrue(vault.contains("return sealed.takeIf { open(it) == plain }"))
        // only the failure's class name is kept for the log, never its message
        assertTrue(vault.contains("lastFailure = it.javaClass.simpleName"))
        assertFalse(vault.contains("Timber"))
        assertFalse("no new library", vault.contains("androidx.security"))
    }

    @Test
    fun `the stored key has one reader and one writer, and the plain copy goes only after a verified sealed write`() {
        val manager = read("$main/license/LicenseManager.kt")
        assertEquals(1, Regex("""getString\(KEY_SUB, null\)""").findAll(manager).count())
        assertEquals(0, Regex("""putString\(KEY_SUB, state""").findAll(manager).count())
        assertTrue(manager.contains("subscriptionKey = readKey(p),"))
        assertTrue(manager.contains(".also { putKey(p, it, state.subscriptionKey) }"))
        val migrate = manager.substringAfter("private fun migrateToSealed(").substringBefore("\n    }\n")
        val write = migrate.indexOf("putString(KEY_SUB_SEALED, sealed).commit()")
        val verify = migrate.indexOf("?.let(LicenseKeyVault::open) != plain) return")
        val remove = migrate.indexOf("p.edit().remove(KEY_SUB).commit()")
        assertTrue(write in 0 until verify && verify < remove)
        // no other file reads the key from the preferences
        File(root, main).walkTopDown().filter { it.extension == "kt" && it.name != "LicenseManager.kt" }.forEach {
            assertFalse("${it.name} reads the stored key directly", it.readText().contains("\"subscription_key"))
        }
    }

    @Test
    fun `a Keystore failure keeps the plain key, an unreadable sealed key asks again, and nothing logs the key`() {
        val manager = read("$main/license/LicenseManager.kt")
        val reader = manager.substringAfter("private fun readKey(").substringBefore("\n    }\n")
        // unreadable sealed copy: the plain one if any, else null (the gate asks for the key again)
        assertTrue(reader.contains("return plain"))
        val writer = manager.substringAfter("private fun putKey(").substringBefore("\n    }\n")
        assertTrue(writer.contains("if (key == null) return"))
        assertTrue(writer.contains("editor.putString(KEY_SUB, key).remove(KEY_SUB_SEALED)"))
        val log = manager.substringAfter("private fun logVaultIssue(").substringBefore("\n    }\n")
        assertTrue(log.contains("Timber.tag(\"License\").w(\"\$what (\${LicenseKeyVault.lastFailure ?: \"unknown\"})\")"))
        Regex("""logVaultIssue\(([^\n]*)\)""").findAll(manager).forEach {
            assertFalse(it.value, it.value.contains("key)") || it.value.contains("plain)") || it.value.contains("\$"))
        }
        // backups still never carry the license preferences
        assertTrue(manager.contains("private const val PREFS = \"jr_license\""))
    }

    @Test
    fun `the purchase email is sealed too, migrated only after a verified sealed write, and a Keystore failure keeps it plain`() {
        val manager = read("$main/license/LicenseManager.kt")
        assertTrue(manager.contains("private const val KEY_EMAIL_SEALED = \"purchase_email_sealed\""))
        val reader = manager.substringAfter("private fun storedEmail(").substringBefore("\n    }\n")
        val write = reader.indexOf("p.edit().putString(KEY_EMAIL_SEALED, fresh).commit()")
        val verify = reader.indexOf("p.getString(KEY_EMAIL_SEALED, null)?.let(LicenseKeyVault::open) == plain")
        val remove = reader.indexOf("p.edit().remove(KEY_EMAIL).commit()")
        assertTrue(write in 0 until verify && verify < remove)
        assertTrue("an unreadable sealed email falls back to the plain copy", reader.contains("return plain"))
        val writer = manager.substringAfter("private fun saveEmail(").substringBefore("\n    }\n")
        assertTrue(writer.contains("p.edit().putString(KEY_EMAIL_SEALED, sealed).remove(KEY_EMAIL).apply()"))
        assertTrue(writer.contains("p.edit().putString(KEY_EMAIL, value).remove(KEY_EMAIL_SEALED).apply()"))
        assertTrue("clearing the email clears both copies", writer.contains("p.edit().remove(KEY_EMAIL).remove(KEY_EMAIL_SEALED).apply()"))
        assertEquals(1, Regex("""getString\(KEY_EMAIL, null\)""").findAll(manager).count())
        File(root, main).walkTopDown().filter { it.extension == "kt" && it.name != "LicenseManager.kt" }.forEach {
            assertFalse("${it.name} reads the stored email directly", it.readText().contains("\"purchase_email"))
        }
    }
}
