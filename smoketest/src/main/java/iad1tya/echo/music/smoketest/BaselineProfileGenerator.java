package iad1tya.echo.music.smoketest;

import android.os.SystemClock;

import androidx.benchmark.macro.junit4.BaselineProfileRule;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.uiautomator.UiObject2;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import kotlin.Unit;

/**
 * Baseline profile capture (.github/workflows/baseline-profile.yml), not a smoke scenario: the app's "profiling" build
 * (the release without R8) walks the journeys a user takes on every launch while ART records what runs. The workflow
 * pulls the resulting {@code *-baseline-prof.txt} as an artifact; it is merged into app/src/main/baselineProfiles by
 * hand. Run only with -PauraBaselineProfile=true and the auraTargetPackage argument pointing at the profiling app.
 */
@RunWith(AndroidJUnit4.class)
public class BaselineProfileGenerator {

    @Rule
    public final BaselineProfileRule rule = new BaselineProfileRule();

    @Test
    public void startupAndMainJourneys() {
        AuraDevice aura = new AuraDevice();
        aura.waitForToneInMediaStore();
        rule.collect(aura.target, 6, 2, scope -> {
            aura.launchCold();
            aura.settleOnHome(120_000);
            scrollHome(aura);

            aura.openTab(aura.appString("search", "Search"));
            SystemClock.sleep(2_000);
            NavigationTest.back(aura, "Search");

            aura.openTab(aura.appString("tab_novedades", "New"));
            SystemClock.sleep(4_000);
            NavigationTest.back(aura, "Novedades");

            aura.openLocalSongs();
            UiObject2 tone = aura.scanUntilToneListed();
            tone.click();
            SystemClock.sleep(5_000);
            openPlayer(aura);
            NavigationTest.back(aura, "Player");

            openSettings(aura);
            NavigationTest.back(aura, "Settings");
            return Unit.INSTANCE;
        });
    }

    private static void scrollHome(AuraDevice aura) {
        int x = aura.device.getDisplayWidth() / 2;
        int h = aura.device.getDisplayHeight();
        for (int i = 0; i < 3; i++) {
            aura.device.swipe(x, h * 75 / 100, x, h * 30 / 100, 20);
            SystemClock.sleep(800);
        }
        for (int i = 0; i < 3; i++) {
            aura.device.swipe(x, h * 30 / 100, x, h * 75 / 100, 20);
            SystemClock.sleep(800);
        }
    }

    /**
     * Ajustes is opened for its code, not checked: the «C · Dial» index (row 1111) no longer shows the label the smoke
     * scenario waits for, and a missed label must not cost the whole capture. Then a scroll through the groups.
     */
    private static void openSettings(AuraDevice aura) {
        try {
            NavigationTest.openSettings(aura);
        } catch (AssertionError e) {
            aura.log("settings not confirmed, capture goes on: " + e.getMessage());
        }
        scrollHome(aura);
    }

    /** The mini player sits right above the bottom bar; a swipe up from it opens the full player. */
    private static void openPlayer(AuraDevice aura) {
        int x = aura.device.getDisplayWidth() / 2;
        int h = aura.device.getDisplayHeight();
        aura.device.swipe(x, h * 84 / 100, x, h * 25 / 100, 25);
        SystemClock.sleep(4_000);
    }
}
