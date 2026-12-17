#!/usr/bin/env bash
# Baseline profile capture (.github/workflows/baseline-profile.yml). Called ONCE inside
# reactivecircus/android-emulator-runner, with the emulator already booted.
#
# Inputs (environment):
#   APP_APK   the app's "profiling" build (release without R8, -Pnosub=true -PauraBaselineProfile=true, x86_64 FOSS)
#   TEST_APK  the :smoketest "profiling" APK (BaselineProfileGenerator)
#   TONE_WAV  the tone written by smoke_tools.py tone (the journey plays it from Library ▸ Local)
#   OUT_DIR   where the profile, the instrumentation output and the logcat go (uploaded as an artifact)
#
# Exit status: 1 when no profile came out.
set -uo pipefail

OUT=${OUT_DIR:?OUT_DIR is required}
mkdir -p "$OUT"
RUNNER="androidx.test.runner.AndroidJUnitRunner"
BT=$(ls -d "${ANDROID_SDK_ROOT:-$ANDROID_HOME}"/build-tools/* | sort -V | tail -n 1)
pkg_of() { "$BT/aapt2" dump packagename "$1" 2>/dev/null | tr -d '\r\n'; }
PKG=$(pkg_of "$APP_APK")
TEST_PKG=$(pkg_of "$TEST_APK")
if [ "$PKG" != "iad1tya.aura.music.dev.profiling" ] || [ -z "$TEST_PKG" ]; then
  echo "::error::unexpected packages: app='$PKG' test='$TEST_PKG'"
  exit 1
fi

adb install -r -t "$APP_APK" || { echo "::error::could not install the profiling app"; exit 1; }
adb install -r -t "$TEST_APK" || { echo "::error::could not install the test APK"; exit 1; }
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
adb shell pm grant "$PKG" android.permission.READ_MEDIA_AUDIO || true
adb shell pm grant "$TEST_PKG" android.permission.READ_MEDIA_AUDIO || true

# Same retry as run_smoke.sh: /sdcard can refuse writes for a few seconds after boot.
TONE_DEST=/sdcard/Music/aura_smoke_tone.wav
TONE_SIZE=$(stat -c %s "$TONE_WAV")
for attempt in $(seq 1 30); do
  adb shell mkdir -p /sdcard/Music > /dev/null 2>&1
  if adb push "$TONE_WAV" "$TONE_DEST" \
     && [ "$(adb shell stat -c %s "$TONE_DEST" 2>/dev/null | tr -d '\r')" = "$TONE_SIZE" ]; then
    break
  fi
  echo "tone push attempt $attempt failed; retrying in 2 s"
  sleep 2
done
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$TONE_DEST" > /dev/null || true

adb logcat -c || true
# Row 1613: the 2026-12-17 run lost the emulator ~1 min into the journey; `adb logcat -d` then waited for the device until the
# job's 180-min limit, with no log. The log is now written live, and every adb call after the journey has its own limit.
free -m || true
adb logcat -v threadtime > "$OUT/logcat-live.txt" 2>&1 &
LOGCAT_PID=$!
timeout 5400 adb shell am instrument -w \
  -e class iad1tya.echo.music.smoketest.BaselineProfileGenerator \
  -e auraTargetPackage "$PKG" \
  -e auraSlowFactor 2 \
  "$TEST_PKG/$RUNNER" > "$OUT/instrument.txt" 2>&1
cat "$OUT/instrument.txt"
kill "$LOGCAT_PID" 2>/dev/null || true
if ! timeout 60 adb wait-for-device; then
  echo "::error::the emulator went away during the capture (see logcat-live.txt)"
  tail -n 20 "$OUT/logcat-live.txt" || true
  # What the journey and the system were doing just before (the artifact cannot always be fetched).
  grep -E "AndroidRuntime|FATAL|beginning of crash|Zygote|TestRunner|MonitoringInstr|BaselineProfile|AuraSmoke|ActivityTaskManager: (START|Displayed)|lowmemorykiller|am_kill|Process .* has died" \
    "$OUT/logcat-live.txt" | tail -n 60 || true
  # Row 1613: the emulator's own process ended (port 5554 refused); the host's memory and kernel say whether it was killed.
  free -m || true
  sudo dmesg 2>/dev/null | grep -iE "oom|killed process|qemu|emulator" | tail -n 20 || true
  exit 1
fi
timeout 120 adb logcat -d -v threadtime > "$OUT/logcat.txt" 2>&1 || true
timeout 60 adb exec-out screencap -p > "$OUT/screen-end.png" 2>/dev/null || true

found=0
for f in $(timeout 60 adb shell find /sdcard/Android/media -name '*-baseline-prof*.txt' 2>/dev/null | tr -d '\r'); do
  timeout 120 adb pull "$f" "$OUT/" && found=1
done
if [ $found -ne 1 ]; then
  echo "::error::no baseline profile was written (see instrument.txt and logcat.txt)"
  exit 1
fi
ls -l "$OUT"
# The profile also goes into the job log (gzip + base64 between markers), for a reader that cannot fetch artifacts.
for f in "$OUT"/*-baseline-prof.txt; do
  [ -f "$f" ] || continue
  echo "AURA_BASELINE_PROFILE_BEGIN $(basename "$f") $(wc -l < "$f")"
  gzip -9c "$f" | base64 -w 0
  echo
  echo "AURA_BASELINE_PROFILE_END"
done
