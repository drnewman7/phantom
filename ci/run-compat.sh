#!/usr/bin/env bash
# Runs inside the emulator job: launches each test app inside PHANTOM and collects evidence.
set -u
OUT=ci-out
mkdir -p "$OUT"
adb shell getprop ro.build.version.release > "$OUT/android.txt"
adb shell getprop ro.build.version.sdk >> "$OUT/android.txt"
adb install -r app/build/outputs/apk/debug/app-debug.apk > "$OUT/install.txt" 2>&1
adb install -r guest/build/outputs/apk/debug/guest-debug.apk >> "$OUT/install.txt" 2>&1
PKGS="dev.phantom.guest"
for f in apps/*.apk; do
  [ -f "$f" ] || continue
  adb install -r "$f" >> "$OUT/install.txt" 2>&1
  PKGS="$PKGS $(basename "$f" .apk)"
done
for pkg in $PKGS; do
  adb logcat -c
  adb shell am force-stop dev.phantom.app
  adb shell am start -W -n dev.phantom.app/.MainActivity --es phantom.autorun "$pkg" > /dev/null 2>&1
  sleep 14
  adb shell dumpsys activity activities | grep -E "topResumedActivity|ResumedActivity" | head -3 > "$OUT/$pkg.top.txt" 2>&1
  adb exec-out screencap -p > "$OUT/$pkg.png"
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/$pkg.ui.xml" > /dev/null 2>&1
  adb logcat -d | grep -E "dev.phantom|AndroidRuntime|FATAL|$pkg|ActivityManager" | head -400 > "$OUT/$pkg.logcat.txt"
  adb shell run-as dev.phantom.app cat files/phantom.log > "$OUT/$pkg.phantom.log" 2>&1
  adb shell run-as dev.phantom.app rm -f files/phantom.log
done
