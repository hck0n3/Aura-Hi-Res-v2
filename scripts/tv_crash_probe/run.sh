#!/usr/bin/env bash
# Temporary probe: opens the APK from cold on an Android TV emulator, with and without Google services (Amazon has none).
set -u
OUT="${1:?out}"; mkdir -p "$OUT"
APK=$(find apk -name '*.apk' | head -1)
PKG=$(find "$ANDROID_HOME/build-tools" -name aapt | sort | tail -1 | xargs -I{} {} dump badging "$APK" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")
echo "pkg=$PKG"
adb wait-for-device
texts() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml | grep -o 'text="[^"]\+"' | cut -c1-70 | head -14 | tr '\n' '|'; echo; }
for mode in google nogoogle; do
  if [ $mode = nogoogle ]; then
    for p in com.google.android.gms com.google.android.gsf com.android.vending; do adb shell pm uninstall --user 0 $p; done
  fi
  adb uninstall "$PKG" >/dev/null 2>&1; adb logcat -c
  echo "== $mode"; adb install -g "$APK" 2>&1 | tail -2
  adb shell monkey -p "$PKG" -c android.intent.category.LEANBACK_LAUNCHER 1 > /dev/null 2>&1
  sleep 15; adb exec-out screencap -p > "$OUT/$mode-0.png"; texts
  # Accept the terms, continue, skip the QR...: OK on what has the focus, down and OK where nothing changes.
  n=1
  for k in DPAD_CENTER "DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_CENTER" "DPAD_DOWN DPAD_RIGHT DPAD_CENTER" "DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_CENTER" "DPAD_RIGHT DPAD_CENTER" "DPAD_DOWN DPAD_CENTER"; do
    for e in $k; do adb shell input keyevent $e; sleep 0.7; done
    sleep 6; adb exec-out screencap -p > "$OUT/$mode-$n.png"; echo "step $n"; texts; n=$((n+1))
  done
  # A second start from closed.
  adb shell am force-stop "$PKG"; adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  sleep 20; adb exec-out screencap -p > "$OUT/$mode-again.png"; texts
  adb shell ps -A | grep "$PKG"
  adb logcat -d -b main,system,crash > "$OUT/$mode-logcat.txt"
  echo "== $mode crashes of Aura:"
  grep -A25 "Process: $PKG\|>>> $PKG\|ANR in $PKG" "$OUT/$mode-logcat.txt" | cut -c1-260 | head -80
done
exit 0
