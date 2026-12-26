package iad1tya.echo.music.legal

/**
 * The in-app privacy policy (registry row 774). The assets are byte-identical copies of PRIVACIDAD.md and
 * PRIVACY_POLICY.md at the repository root, which stay the canonical text: change the root files and copy them
 * here (PrivacyPolicyAssetTest fails while they differ).
 */
object PrivacyPolicyInfo {
    /**
     * The version the policy documents state («**Versión:** 9»). Raising it shows the one-time «Política de privacidad
     * actualizada» notice to everyone who read an older one (LegalNotices.policyNoticeOwed); LegalVersionsGuardTest keeps it
     * equal to the documents.
     */
    const val POLICY_VERSION = 10

    /** The primary (Spanish) version. */
    const val ASSET_ES = "legal/PRIVACIDAD.md"

    /** The English translation, shown for every other app language. */
    const val ASSET_EN = "legal/PRIVACY_POLICY.md"

    /** [language] is the ISO 639 code of the app's current locale (es-419, es-ES… all start with "es"). */
    fun assetFor(language: String): String = if (language.equals("es", ignoreCase = true)) ASSET_ES else ASSET_EN
}

private val markdownLink = Regex("""\[([^\]]+)]\([^)\s]+\)""")

/**
 * The legal reader has no links or code spans: `[text](target)` reads as its text (the policy links to repository
 * paths that mean nothing in the app) and backticks are dropped. The terms use neither, so they read as before.
 */
internal fun stripInlineMarkdown(line: String): String =
    markdownLink.replace(line) { it.groupValues[1] }.replace("`", "")
