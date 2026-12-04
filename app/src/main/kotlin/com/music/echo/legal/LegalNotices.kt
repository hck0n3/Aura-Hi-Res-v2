package iad1tya.echo.music.legal

/** The pure rules of the legal screens (JVM-tested). */
object LegalNotices {
    /**
     * The app build stored with the terms acceptance ([iad1tya.echo.music.constants.TermsAcceptedAppVersionKey]): the first
     * acceptance's, kept when the user accepts a newer version of the terms. [iad1tya.echo.music.ui.screens.welcome.WelcomeFlow]
     * tells an install that predates the new welcome by it, so a re-acceptance on a newer build must not erase it.
     */
    fun firstAcceptanceBuild(stored: Int, current: Int): Int = if (stored > 0) stored else current
}
