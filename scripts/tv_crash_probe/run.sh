#!/usr/bin/env bash
# Temporary probe: opens the PUBLISHED APKs from cold on an Android TV emulator and keeps logcat + screenshots.
set -u
OUT="${1:?out}"; mkdir -p "$OUT"
adb wait-for-device
adb shell getprop > "$OUT/props.txt"
adb shell pm list features > "$OUT/features.txt"
for tag in v2.0.79 v2.0.80-beta27; do
  apk=$(ls apks/$tag/*universal.apk | head -1)
  adb uninstall iad1tya.aura.music >/dev/null 2>&1
  adb logcat -c
  echo "== $tag install"; adb install "$apk" 2>&1 | tail -3
  adb shell monkey -p iad1tya.aura.music -c android.intent.category.LEANBACK_LAUNCHER 1 > "$OUT/$tag-monkey.txt" 2>&1
  for t in 5 15 25 45; do
    sleep 10; adb exec-out screencap -p > "$OUT/$tag-$t.png"
    adb shell ps -A | grep aura
  done
  for k in DPAD_DOWN DPAD_DOWN DPAD_CENTER DPAD_RIGHT DPAD_CENTER; do adb shell input keyevent $k; sleep 3; done
  adb exec-out screencap -p > "$OUT/$tag-keys.png"
  adb logcat -d -b main,system,crash > "$OUT/$tag-logcat.txt"
  adb logcat -d -b crash > "$OUT/$tag-crash.txt"
  echo "== $tag crash markers"
  grep -n -A45 "FATAL EXCEPTION\|App crashed\|Fatal signal\|ANR in\|CrashActivity" "$OUT/$tag-logcat.txt" | head -200
done
exit 0
