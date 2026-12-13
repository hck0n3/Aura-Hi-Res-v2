package iad1tya.echo.music.ui.screens.welcome

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.BuildConfig
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.LastOpenedVersionCodeKey
import iad1tya.echo.music.constants.OnboardingArtistsDoneKey
import iad1tya.echo.music.constants.TermsAcceptedAppVersionKey
import iad1tya.echo.music.constants.WelcomeDoneKey
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.utils.rememberPreference

/**
 * Row 1143 (owner 2026-12-13, first-launch suggestion 1): one short dash per step this install is shown
 * ([WelcomeFlow.stepsShown]), lit up to [step], and «Paso N de M» under them. Drawn by the new look's steps only (they call it
 * inside their [rememberWelcomePortada] branch) and above their title; the licence screen is `license/`'s and carries none,
 * but it is counted where the build shows it. Static: nothing animates or runs while it is on screen.
 */
@Composable
internal fun WelcomeStepIndicator(step: WelcomeFlow.Step, modifier: Modifier = Modifier) {
    val steps = WelcomeFlow.stepsShown(licenceShown = BuildConfig.REQUIRE_SUBSCRIPTION)
    val number = steps.indexOf(step) + 1
    if (number == 0) return
    Column(modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            steps.forEachIndexed { index, _ ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(if (index < number) AuraPalette.Teal else AuraPalette.OnGroundDisabled),
                )
            }
        }
        Text(
            text = stringResource(R.string.welcome_step_of, number, steps.size),
            style = AuraType.RowSubtitle,
            color = AuraPalette.OnGroundMuted,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/**
 * Row 1143: is this launch inside the welcome ([WelcomeFlow.showWelcome])? The terms screen also comes back for everybody when
 * their version goes up; only a fresh install's own acceptance is step 1 of the welcome.
 */
@Composable
internal fun rememberWelcomeOwed(): Boolean {
    val welcomeDone by rememberPreference(WelcomeDoneKey, defaultValue = false)
    val lastOpenedVersionCode by rememberPreference(LastOpenedVersionCodeKey, defaultValue = WelcomeFlow.NEVER_OPENED)
    val onboardingArtistsDone by rememberPreference(OnboardingArtistsDoneKey, defaultValue = false)
    val termsAcceptedAppVersionCode by rememberPreference(TermsAcceptedAppVersionKey, defaultValue = 0)
    return WelcomeFlow.showWelcome(
        welcomeDone = welcomeDone,
        lastOpenedVersionCode = lastOpenedVersionCode,
        onboardingArtistsDone = onboardingArtistsDone,
        termsAcceptedAppVersionCode = termsAcceptedAppVersionCode,
    )
}
