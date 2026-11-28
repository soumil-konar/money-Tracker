#!/usr/bin/env bash
# Smoke test for the shrunk (R8) release build, run inside an emulator by CI.
# Installs the APK, launches it, delivers a bank SMS to the receiver, pokes the UI with random
# input, then fails if the app crashed or hit an R8-style error (missing class/method).
# Usage: smoke-test.sh <path-to-apk>
set -u

PKG=com.moneytracker.app
APK=${1:?usage: smoke-test.sh <apk>}
LOG=smoke-logcat.txt

# A command that must succeed; otherwise report and stop.
need() { "$@" || { echo "::error title=Smoke test::command failed: $*"; exit 1; }; }

adb wait-for-device
adb shell input keyevent 82 >/dev/null 2>&1 || true   # dismiss keyguard

need adb install -r "$APK"
adb shell pm grant "$PKG" android.permission.RECEIVE_SMS || true
adb shell pm grant "$PKG" android.permission.READ_SMS || true
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true

adb logcat -c

echo "== launch"
adb shell am start -W -n "$PKG/.MainActivity" || true
sleep 20
if [ -z "$(adb shell pidof "$PKG" | tr -d '\r')" ]; then
  echo "::error title=Smoke test::app is not running 20 s after launch"
  adb logcat -d -b all > "$LOG"
  tail -n 80 "$LOG" | sed 's/^/  /'
  exit 1
fi

echo "== deliver a bank SMS (exercises SmsReceiver, Koin, ingestion, Room)"
adb emu sms send AD-HDFCBK "Rs.450.00 debited from A/c XX1234 on 28-11-26 to SWIGGY. Avl bal Rs 5,000.00" || echo "emu sms not available"
sleep 15

echo "== random UI input"
adb shell monkey -p "$PKG" --throttle 200 --pct-syskeys 0 --pct-appswitch 0 -s 42 300 || true
sleep 5

adb logcat -d -b all > "$LOG"

problems=""
if grep -q "Process: $PKG" "$LOG"; then
  problems="$problems"$'\n'"CRASH:"$'\n'"$(grep -A 25 'FATAL EXCEPTION' "$LOG" | head -n 60)"
fi
if grep -q "ANR in $PKG" "$LOG"; then
  problems="$problems"$'\n'"ANR in $PKG"
fi
shrinker=$(grep -E "ClassNotFoundException|NoClassDefFoundError|NoSuchMethodError|NoSuchFieldError|IllegalAccessError|AbstractMethodError" "$LOG" | grep -i "moneytracker" | head -n 10)
if [ -n "$shrinker" ]; then
  problems="$problems"$'\n'"R8/linkage errors:"$'\n'"$shrinker"
fi
if [ -z "$(adb shell pidof "$PKG" | tr -d '\r')" ]; then
  problems="$problems"$'\n'"app process is gone after the test"
fi

if [ -n "$problems" ]; then
  msg=${problems//'%'/'%25'}
  msg=${msg//$'\r'/'%0D'}
  msg=${msg//$'\n'/'%0A'}
  echo "::error title=Release smoke test failed::${msg:0:60000}"
  exit 1
fi

echo "Smoke test passed: app launched, handled an SMS and random input without crashing."
