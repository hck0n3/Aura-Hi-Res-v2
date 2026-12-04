package iad1tya.echo.music.legal

/** The pure rules of the legal screens (JVM-tested). */
object LegalNotices {
    /**
     * The app build stored with the terms acceptance ([iad1tya.echo.music.constants.TermsAcceptedAppVersionKey]): the first
     * acceptance's, kept when the user accepts a newer version of the terms. [iad1tya.echo.music.ui.screens.welcome.WelcomeFlow]
     * tells an install that predates the new welcome by it, so a re-acceptance on a newer build must not erase it.
     */
    fun firstAcceptanceBuild(stored: Int, current: Int): Int = if (stored > 0) stored else current

    /**
     * The privacy policy version recorded as read when the terms are accepted: a first acceptance (a fresh install, which
     * accepts everything as it is now) reads the current policy; a re-acceptance leaves the record as it was, so the
     * «Política de privacidad actualizada» notice still comes ([policyNoticeOwed]).
     */
    fun policySeenOnAcceptance(previousAcceptedTerms: Int, storedSeen: Int): Int =
        if (previousAcceptedTerms <= 0) maxOf(storedSeen, PrivacyPolicyInfo.POLICY_VERSION) else storedSeen

    /** The one-time «Política de privacidad actualizada» notice is owed while the last policy read is older than the current one. */
    fun policyNoticeOwed(seenVersion: Int): Boolean = seenVersion < PrivacyPolicyInfo.POLICY_VERSION
}
